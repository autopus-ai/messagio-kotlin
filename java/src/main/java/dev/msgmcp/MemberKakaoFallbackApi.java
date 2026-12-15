package dev.msgmcp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberKakaoFallbackModels.*;

/**
 * The locally reachable half of head 72: the Kakao-to-SMS fallback of one brand-message template
 * (KBF09-KBF11) and the batch sender-number update (KBF12).
 *
 * Nothing here sends anything. The fallback fires server-side, once, after result aggregation
 * and only for the recipients the Kakao send failed for, and it carries the untemplated body
 * exactly as configured. The broadcast request, its pause, resume and terminate, both estimates
 * and the send-group dispatch and cancellation are credential-blocked vendor calls or
 * money-moving claims and are not exposed.
 *
 * The advertising flag defaults to true when the request omits it. That default is the
 * server's: an omitted flag travels omitted. The advertising trio is carried and surfaced and
 * never required, which is the reference's behaviour and an open decision. The sender-number
 * pattern and the batch scan cap are server-side configuration and are not restated here.
 *
 * No route in this family declares an idempotency key, so none is sent and none is minted.
 */
public final class MemberKakaoFallbackApi {
    private static final int BODY_MAX = 65536;
    private static final Set<String> REQUIRED = Set.of("id", "workspace_id", "scope", "channel",
        "sender_number", "body", "advertising", "advertising_compliance");
    private static final Set<String> FIELDS = Set.of("id", "workspace_id", "scope", "channel",
        "sender_number", "body", "advertising", "advertising_compliance", "template_id",
        "template_group_key", "title", "images", "unsubscribe_number", "unsubscribe_code",
        "company_name");
    private final MemberRoutes routes;
    MemberKakaoFallbackApi(MemberRoutes routes) { this.routes = routes; }

    private String fallbackUrl(String templateId) {
        return routes.v1("/kakao/brand-templates/") + Inputs.segment(templateId) + "/fallback";
    }

    /** KBF09. A template with no fallback answers not-found; no empty row is invented here. */
    public KakaoFallback kakaoTemplateFallback(String templateId) {
        return project(routes.read(fallbackUrl(templateId)));
    }

    /**
     * KBF10: configures or replaces the fallback. The body is untemplated and is sent exactly as
     * configured; an omitted advertising flag means true on the server.
     */
    public KakaoFallback replaceKakaoTemplateFallback(String templateId, KakaoFallbackInput input) {
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("fallback", body(input));
        return project(routes.accept(fallbackUrl(templateId), "PUT", Json.write(payload), null,
            BODY_MAX, 200).body());
    }

    /** KBF11. The answer says whether a row was actually removed, so a repeat is safe. */
    public boolean deleteKakaoTemplateFallback(String templateId) {
        Map<String,Object> m = routes.accept(fallbackUrl(templateId), "DELETE", null, null,
            BODY_MAX, 200).body();
        Results.protocol(m.keySet().containsAll(Set.of("deleted")) && m.get("deleted") instanceof Boolean);
        return (Boolean) m.get("deleted");
    }

    /**
     * KBF12: points a batch of templates' fallbacks at one sender number. Only templates that
     * already carry a fallback are touched, so the answer counts what was updated rather than
     * what was asked for.
     */
    public long updateKakaoFallbackSenderNumber(List<String> templateIds, String senderNumber) {
        MsgmcpException.require(templateIds != null && !templateIds.isEmpty()
            && new HashSet<>(templateIds).size() == templateIds.size()
            && senderNumber != null && !senderNumber.isEmpty());
        List<Object> ids = new ArrayList<>();
        for (String id : templateIds) {
            Inputs.segment(id);
            ids.add(id);
        }
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("template_ids", ids);
        payload.put("sender_number", senderNumber);
        Map<String,Object> m = routes.accept(routes.v1("/kakao/fallback-sender-updates"), "POST",
            Json.write(payload), null, BODY_MAX, 200).body();
        Results.protocol(m.keySet().containsAll(Set.of("updated")));
        long updated = Json.number(m, "updated");
        Results.protocol(updated >= 0);
        return updated;
    }

    private static Map<String,Object> body(KakaoFallbackInput input) {
        MsgmcpException.require(input != null && input.channel() != null);
        // The sender-number pattern is server-side configuration carrying the reference's
        // value, so only presence is checked: inventing one would refuse what the server takes.
        MsgmcpException.require(input.senderNumber() != null && !input.senderNumber().isEmpty());
        Inputs.bytes(input.body(), BODY_MAX, true);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("channel", input.channel().name());
        out.put("sender_number", input.senderNumber());
        out.put("body", input.body());
        if (input.title() != null) {
            Inputs.bytes(input.title(), 4096, true);
            out.put("title", input.title());
        }
        // An omitted flag stays omitted: substituting the server's default would hide which
        // value the caller actually chose.
        if (input.advertising() != null) out.put("advertising", input.advertising());
        if (input.images() != null) {
            // Images belong to the MMS fallback alone, and an empty array is not an image list.
            MsgmcpException.require(input.channel() == KakaoFallbackChannel.MMS
                && !input.images().isEmpty());
            for (String image : input.images())
                MsgmcpException.require(image != null && !image.isEmpty());
            out.put("images", List.copyOf(input.images()));
        }
        // The advertising trio is carried and never required.
        trio(out, "unsubscribe_number", input.unsubscribeNumber());
        trio(out, "unsubscribe_code", input.unsubscribeCode());
        trio(out, "company_name", input.companyName());
        return out;
    }

    private static void trio(Map<String,Object> out, String key, String value) {
        if (value == null) return;
        MsgmcpException.require(!value.isEmpty());
        out.put(key, value);
    }

    private static String optional(Map<String,Object> m, String key) {
        Object value = m.get(key);
        if (value == null) return null;
        Results.protocol(value instanceof String && !((String) value).isEmpty());
        return (String) value;
    }

    private static KakaoFallback project(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(REQUIRED));
        Results.protocol(m.get("advertising") instanceof Boolean);
        KakaoFallbackScope scope;
        KakaoFallbackChannel channel;
        try {
            scope = KakaoFallbackScope.valueOf(Json.string(m, "scope"));
            channel = KakaoFallbackChannel.valueOf(Json.string(m, "channel"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        String templateId = optional(m, "template_id");
        String groupKey = optional(m, "template_group_key");
        // A template row names its template and a group row names its group key; a row naming
        // neither, or both, does not identify what it configures.
        Results.protocol((scope == KakaoFallbackScope.TEMPLATE ? templateId : groupKey) != null
            && (templateId == null || groupKey == null));
        List<String> images = null;
        if (m.get("images") != null) {
            Results.protocol(m.get("images") instanceof List<?>);
            List<String> rows = new ArrayList<>();
            for (Object row : (List<?>) m.get("images")) {
                Results.protocol(row instanceof String && !((String) row).isEmpty());
                rows.add((String) row);
            }
            Results.protocol(rows.isEmpty() || channel == KakaoFallbackChannel.MMS);
            images = List.copyOf(rows);
        }
        String id = Json.string(m, "id");
        String workspace = Json.string(m, "workspace_id");
        Results.protocol(MemberResults.identifier(id) && MemberResults.identifier(workspace));
        return new KakaoFallback(id, workspace, scope, templateId, groupKey, channel,
            Json.string(m, "sender_number"), Json.string(m, "body"), optional(m, "title"),
            (Boolean) m.get("advertising"), images, optional(m, "unsubscribe_number"),
            optional(m, "unsubscribe_code"), optional(m, "company_name"),
            MemberResults.advertisingCompliance(m.get("advertising_compliance")));
    }
}
