package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberRcsAdminModels.*;

/**
 * Head 73's member surface: the chatbot administration rows (RCA01-RCA03, RCA05), the per-brand
 * template fallback (RCA06, RCA07), the brand layouts (RCA08-RCA10) and the four daily
 * statistics aggregates (RCA11).
 *
 * The subscription-certificate upload (RCA04) is absent. Its body is provider certificate
 * material whose accepted types and size cap are operator configuration, and the call needs an
 * RBC brand key, client id and client secret that do not exist yet, so no method pretends to
 * make it.
 *
 * Approval belongs to the provider: these calls forward and record, they never decide. A chatbot
 * status outside our eleven-value vocabulary is refused as a protocol failure rather than
 * coerced to UNKNOWN. Layout validation is inert until the provider's rules are fetched, and the
 * surface read carries that state as {@code rulesFetched}.
 *
 * The page-size floor and ceiling, the menu depth and node ceilings and the message-length
 * bounds are operator or server configuration and are not restated here. The page limit itself
 * is required, because the route refuses a listing that states none and none is invented.
 *
 * No route in this family declares an idempotency key, so none is sent and no uncertain outcome
 * is retried: read the collection back instead.
 */
public final class MemberRcsAdminApi {
    private static final int BODY_MAX = 262144;
    private final MemberRoutes routes;
    MemberRcsAdminApi(MemberRoutes routes) { this.routes = routes; }

    // Every row is parented by the exact NORMAL connection and the exact brand it administers.
    private String brandPath(String connectionId, String brandId, String suffix) {
        MsgmcpException.require(brandId != null && brandId.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,12}"));
        return routes.v1("/rcs/connections/" + Inputs.segment(connectionId) + "/brands/"
            + Inputs.segment(brandId) + suffix);
    }
    private String chatbotPath(String connectionId, String brandId, String chatbotId) {
        return brandPath(connectionId, brandId, "/chatbot-admin/" + Inputs.segment(chatbotId));
    }
    private String layoutPath(String connectionId, String brandId, String layoutId) {
        return brandPath(connectionId, brandId, "/brand-layouts/" + Inputs.segment(layoutId));
    }
    private static String page(AdminPageQuery query) {
        MsgmcpException.require(query != null && query.limit() >= 1);
        MsgmcpException.require(query.offset() == null || query.offset() >= 0);
        Map<String,String> values = new LinkedHashMap<>();
        if (query.offset() != null) values.put("offset", String.valueOf(query.offset()));
        values.put("limit", String.valueOf(query.limit()));
        return Inputs.query(values);
    }

    /** RCA01 GET. The limit is required: a listing with none cannot be answered. */
    public ChatbotPage listRcsChatbots(String connectionId, String brandId,
            AdminPageQuery query) {
        String url = brandPath(connectionId, brandId, "/chatbot-admin") + page(query);
        return MemberRcsAdminResults.chatbotPage(routes.read(url), brandId);
    }

    /** RCA01 POST. The provider decides approval; the states it reports arrive back here. */
    public List<Chatbot> createRcsChatbots(String connectionId, String brandId,
            List<ChatbotForm> forms) {
        MsgmcpException.require(forms != null && !forms.isEmpty());
        List<Object> bodies = new ArrayList<>();
        for (ChatbotForm form : forms) bodies.add(MemberRcsAdminRequests.chatbot(form));
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("chatbots", bodies);
        Map<String,Object> answer = routes.accept(
            brandPath(connectionId, brandId, "/chatbot-admin"), "POST", Json.write(payload), null,
            BODY_MAX, 200).body();
        return MemberRcsAdminResults.chatbotList(answer, brandId);
    }

    /** RCA02 PUT. The whole form is replaced; the chatbot id is the path's. */
    public Chatbot updateRcsChatbot(String connectionId, String brandId, String chatbotId,
            ChatbotForm form) {
        String body = Json.write(MemberRcsAdminRequests.chatbot(form));
        return MemberRcsAdminResults.chatbot(routes.accept(
            chatbotPath(connectionId, brandId, chatbotId), "PUT", body, null, BODY_MAX, 200)
            .body(), brandId);
    }

    /** RCA02 DELETE. The answer names the chatbot that was removed. */
    public String deleteRcsChatbot(String connectionId, String brandId, String chatbotId) {
        return MemberRcsAdminResults.deletion(routes.accept(
            chatbotPath(connectionId, brandId, chatbotId), "DELETE", null, null, BODY_MAX, 200)
            .body());
    }

    /** RCA03. Withdrawing a submission is forwarded and the provider's state comes back. */
    public Chatbot cancelRcsChatbotApproval(String connectionId, String brandId,
            String chatbotId) {
        String url = chatbotPath(connectionId, brandId, chatbotId) + "/cancel-approval";
        return MemberRcsAdminResults.chatbot(
            routes.accept(url, "POST", null, null, BODY_MAX, 200).body(), brandId);
    }

    /** RCA05. Three answers, not two: elsewhere is refused for a different reason than ours. */
    public ChatbotAvailability rcsChatbotAvailability(String connectionId, String brandId,
            String chatbotId) {
        String url = chatbotPath(connectionId, brandId, chatbotId) + "/availability";
        return MemberRcsAdminResults.availability(routes.read(url));
    }

    /** RCA06. One page of the brand's stored fallbacks. */
    public FallbackPage listRcsTemplateFallbacks(String connectionId, String brandId,
            AdminPageQuery query) {
        String url = brandPath(connectionId, brandId, "/template-fallbacks") + page(query);
        return MemberRcsAdminResults.fallbackPage(routes.read(url), brandId);
    }

    /** RCA07 GET. The advertising decision is fail-closed, not the raw flag. */
    public TemplateFallback rcsTemplateFallback(String connectionId, String brandId,
            String messagebaseId) {
        String url = brandPath(connectionId, brandId, "/template-fallbacks/"
            + Inputs.segment(messagebaseId));
        return MemberRcsAdminResults.fallback(routes.read(url), brandId);
    }

    /** RCA07 PUT. The advertiser name and both unsubscribe halves are required here. */
    public TemplateFallback replaceRcsTemplateFallback(String connectionId, String brandId,
            String messagebaseId, TemplateFallbackInput input) {
        String url = brandPath(connectionId, brandId, "/template-fallbacks/"
            + Inputs.segment(messagebaseId));
        String body = Json.write(MemberRcsAdminRequests.fallback(input));
        return MemberRcsAdminResults.fallback(
            routes.accept(url, "PUT", body, null, BODY_MAX, 200).body(), brandId);
    }

    /** RCA08 GET. {@code rulesFetched} is the inert-validation state, read not inferred. */
    public LayoutSurface listRcsLayouts(String connectionId, String brandId) {
        return MemberRcsAdminResults.layoutSurface(
            routes.read(brandPath(connectionId, brandId, "/brand-layouts")));
    }

    /** RCA08 POST. While the provider rules are unfetched the arrangement is not validated. */
    public Layout createRcsLayout(String connectionId, String brandId, LayoutInput input) {
        String body = Json.write(MemberRcsAdminRequests.layout(input));
        return MemberRcsAdminResults.layout(routes.accept(
            brandPath(connectionId, brandId, "/brand-layouts"), "POST", body, null, BODY_MAX,
            200).body());
    }

    /** RCA09 PUT. */
    public Layout updateRcsLayout(String connectionId, String brandId, String layoutId,
            LayoutInput input) {
        String body = Json.write(MemberRcsAdminRequests.layout(input));
        return MemberRcsAdminResults.layout(routes.accept(
            layoutPath(connectionId, brandId, layoutId), "PUT", body, null, BODY_MAX, 200)
            .body());
    }

    /** RCA09 DELETE. */
    public String deleteRcsLayout(String connectionId, String brandId, String layoutId) {
        return MemberRcsAdminResults.deletion(routes.accept(
            layoutPath(connectionId, brandId, layoutId), "DELETE", null, null, BODY_MAX, 200)
            .body());
    }

    /** RCA10. The usage toggle is its own route and its own write. */
    public Layout setRcsLayoutUsage(String connectionId, String brandId, String layoutId,
            boolean inUse) {
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("in_use", inUse);
        String url = layoutPath(connectionId, brandId, layoutId) + "/usage";
        return MemberRcsAdminResults.layout(routes.accept(url, "PUT", Json.write(payload), null,
            BODY_MAX, 200).body());
    }

    /** RCA11. The rows carry the provider's sentinels and nothing rewrites them. */
    public StatisticPage rcsStatistics(String connectionId, String brandId, StatisticKind kind,
            StatisticQuery query) {
        MsgmcpException.require(kind != null && query != null);
        MsgmcpException.require(query.startDate() != null
            && query.startDate().matches("[0-9]{8}"));
        MsgmcpException.require(query.endDate() != null && query.endDate().matches("[0-9]{8}"));
        MsgmcpException.require(query.startDate().compareTo(query.endDate()) <= 0);
        MsgmcpException.require(query.groupId() != null && !query.groupId().isEmpty());
        MsgmcpException.require(query.chatbotId() == null || !query.chatbotId().isEmpty());
        Map<String,String> values = new LinkedHashMap<>();
        values.put("start_date", query.startDate());
        values.put("end_date", query.endDate());
        values.put("group_id", query.groupId());
        if (query.chatbotId() != null) values.put("chatbot_id", query.chatbotId());
        String url = brandPath(connectionId, brandId, "/rcs-statistics/" + kind.name())
            + Inputs.query(values);
        return MemberRcsAdminResults.statistics(routes.read(url), brandId);
    }
}
