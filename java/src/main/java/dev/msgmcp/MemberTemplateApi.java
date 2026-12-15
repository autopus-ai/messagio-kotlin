package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberTemplateModels.*;
import static dev.msgmcp.MemberTemplateResults.*;

/**
 * Member template administration: Kakao template trash/restore, RCS template administration and
 * automation routines. RTM11 (raw image upload) and the four provider-payload RTM08 command arms
 * are deliberately absent. An UNKNOWN outcome is surfaced as unknown and never retried here.
 */
public final class MemberTemplateApi {
    private final MemberRoutes routes;
    MemberTemplateApi(MemberRoutes routes) { this.routes = routes; }

    // KKT01: the trash read is closed to DELETED rows; no state or keyword narrowing is offered.
    public KakaoTemplateTrashPage listKakaoTemplateTrash(String profileId, KakaoTemplateQuery query) {
        Integer limit = query == null ? null : query.limit();
        String url = routes.v1("/kakao/profiles/" + segment(profileId, 128) + "/templates/trash")
            + Inputs.query(MemberResults.pageValues(limit, query == null ? null : query.cursor(), "cursor", true));
        return kakaoTrash(routes.read(url), profileId, limit);
    }
    // KKT02: a local transition at the caller's exact version; no provider un-delete is claimed.
    public KakaoTemplateRestoreResult restoreKakaoTemplate(String profileId, String templateId,
            long expectedVersion, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        String url = routes.v1("/kakao/profiles/" + segment(profileId, 128) + "/templates/"
            + segment(templateId, 128) + "/restore");
        return kakaoRestore(routes.mutate(url, "POST", version(expectedVersion, 1), idempotencyKey, 200),
            profileId, templateId);
    }
    // RTM01, RTM02: templates under the exact connection and brand parents.
    public RcsTemplatePage listRcsTemplates(String connectionId, String brandId, RcsTemplatePageQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) page(values, query.offset(), query.limit());
        return templates(routes.read(brand(connectionId, brandId, "/templates") + Inputs.query(values)), brandId, query);
    }
    public RcsTemplateDetail getRcsTemplate(String connectionId, String brandId, String messagebaseId) {
        return detail(routes.read(brand(connectionId, brandId,
            "/templates/" + providerSegment(messagebaseId, 40))), brandId, messagebaseId, 40, 40, null);
    }
    // RTM03, RTM04: the provider's shared "common" brand, still authorized against the path brand.
    public RcsCommonFormatPage listRcsTemplateCommonFormats(String connectionId, String brandId,
            RcsCommonFormatQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) {
            choice(values, "product_code", query.productCode(), PRODUCTS);
            choice(values, "card_type", query.cardType(), CARD_TYPES);
            page(values, query.offset(), query.limit());
        }
        return commonFormats(routes.read(brand(connectionId, brandId, "/template-common-formats")
            + Inputs.query(values)), query);
    }
    public RcsTemplateDetail getRcsTemplateCommonFormat(String connectionId, String brandId, String messagebaseId) {
        return detail(routes.read(brand(connectionId, brandId, "/template-common-formats/"
            + providerSegment(messagebaseId, 128))), "common", messagebaseId, 128, 200, PRODUCTS);
    }
    // RTM05, RTM06: the immutable form catalog a command later selects from.
    public RcsFormPage listRcsTemplateForms(String connectionId, String brandId, RcsFormQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) {
            choice(values, "card_type", query.cardType(), CARD_TYPES);
            bounded(values, "biz_condition", query.bizCondition());
            bounded(values, "biz_category", query.bizCategory());
            choice(values, "biz_service", query.bizService(), BIZ_SERVICES);
            page(values, query.offset(), query.limit());
        }
        return forms(routes.read(brand(connectionId, brandId, "/template-forms") + Inputs.query(values)), query);
    }
    public RcsFormDetail getRcsTemplateForm(String connectionId, String brandId, String formId) {
        return formDetail(routes.read(brand(connectionId, brandId,
            "/template-forms/" + providerSegment(formId, 40))), formId);
    }
    // RTM07: a top-level array of logos; a standalone logo read omits type_name.
    public List<RcsFormLogo> listRcsTemplateFormLogos(String connectionId, String brandId, String formId) {
        List<RcsFormLogo> logos = new ArrayList<>();
        for (Object row : routes.readArray(brand(connectionId, brandId,
                "/template-forms/" + providerSegment(formId, 40) + "/logo"))) logos.add(logo(Json.object(row)));
        unique(logos.stream().map(RcsFormLogo::id).toList());
        return List.copyOf(logos);
    }
    // RTM08: only the closed cancel and delete arms. Success is provider receipt evidence and is
    // never an approval, dispatch or remote-deletion claim.
    public RcsTemplateOperationAttempt submitRcsTemplateOperation(String connectionId, String brandId,
            RcsTemplateOperationCommand command, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(command != null && ("cancel".equals(command.operation())
            || "delete".equals(command.operation()))
            && command.messagebaseId().matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,39}"));
        Map<String,Object> command_body = new LinkedHashMap<>();
        command_body.put("operation", command.operation());
        command_body.put(command.operation(), Map.of("messagebase_id", command.messagebaseId()));
        String body = Json.write(command_body);
        String url = brand(connectionId, brandId, "/template-operations");
        return attempt(routes.mutate(url, "POST", body, idempotencyKey, 200), brandId, null, false);
    }
    // RTM09, RTM10: the only two ways to resolve an UNKNOWN attempt, both read-only.
    public RcsTemplateOperationAttempt getRcsTemplateOperation(String connectionId, String brandId, String attemptId) {
        return attempt(routes.read(brand(connectionId, brandId,
            "/template-operations/" + segment(attemptId, 128))), brandId, attemptId, true);
    }
    public RcsTemplateOperationAttempt lookupRcsTemplateOperation(String connectionId, String brandId,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        String url = brand(connectionId, brandId, "/template-operation-lookups");
        return attempt(routes.mutate(url, "GET", null, idempotencyKey, 200), brandId, null, true);
    }
    // RTM12, RTM13: local binding metadata; retirement is local and forbids an idempotency key.
    public RcsTemplateFileBinding getRcsTemplateFile(String connectionId, String brandId, String fileId) {
        return binding(routes.read(brand(connectionId, brandId,
            "/template-files/" + segment(fileId, 128))), brandId, fileId, null);
    }
    public RcsTemplateFileBinding retireRcsTemplateFile(String connectionId, String brandId, String fileId) {
        String url = brand(connectionId, brandId, "/template-files/" + segment(fileId, 128));
        return binding(routes.mutate(url, "DELETE", null, null, 200), brandId, fileId, "RETIRED");
    }
    // ATM01 to ATM07. The feature key is a declared enum and is never defaulted.
    public AutomationRoutineList listAutomationRoutines() { return routines(routes.read(routes.v1("/automation-routines"))); }
    public AutomationRoutine setAutomationRoutine(String featureKey, AutomationRoutineSetting setting,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(setting != null && FEATURE_KEYS.contains(featureKey)
            && setting.weekdays() >= 1 && setting.weekdays() <= 127
            && setting.sendHour() >= 8 && setting.sendHour() <= 20
            && setting.expectedVersion() >= 0 && setting.expectedVersion() <= 9007199254740991L);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("enabled", setting.enabled());
        if (setting.senderId() != null) {
            MsgmcpException.require(MemberResults.identifier(setting.senderId()));
            body.put("sender_id", setting.senderId());
        }
        if (setting.body() != null) {
            MsgmcpException.require(!setting.body().isEmpty() && setting.body().length() <= 2000);
            body.put("body", setting.body());
        }
        body.put("weekdays", (long) setting.weekdays());
        body.put("send_hour", (long) setting.sendHour());
        body.put("expected_version", setting.expectedVersion());
        String url = routes.v1("/automation-routines/" + featureKey);
        return routine(routes.mutate(url, "POST", Json.write(body), idempotencyKey, 200), featureKey);
    }
    public AutomationExclusionPage listAutomationExclusions(AutomationExclusionQuery query) {
        String url = routes.v1("/automation-exclusions") + Inputs.query(MemberResults.pageValues(
            query == null ? null : query.limit(), query == null ? null : query.cursor(), "cursor", true));
        return exclusions(routes.read(url), query);
    }
    public AutomationExclusion createAutomationExclusion(String recipient, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return exclusion(routes.mutate(routes.v1("/automation-exclusions"), "POST",
            recipientBody(recipient), idempotencyKey, 201));
    }
    public AutomationExclusionRelease releaseAutomationExclusion(String exclusionId, long expectedVersion,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(MemberResults.identifier(exclusionId));
        String url = routes.v1("/automation-exclusions/" + exclusionId + "/release");
        return release(routes.mutate(url, "POST", version(expectedVersion, 1), idempotencyKey, 200), exclusionId);
    }
    public AutomationExclusionLink createAutomationExclusionLinks(String recipient, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return link(routes.mutate(routes.v1("/automation-exclusions/links"), "POST",
            recipientBody(recipient), idempotencyKey, 200));
    }
    public AutomationPendingPreview automationPendingPreview(String featureKey) {
        MsgmcpException.require(FEATURE_KEYS.contains(featureKey));
        return preview(routes.read(routes.v1("/automation-routines/" + featureKey + "/pending-preview")), featureKey);
    }

    private static String recipientBody(String value) {
        MsgmcpException.require(Inputs.e164(value));
        return Json.write(Map.of("recipient", value));
    }
    private static String version(long value, long low) {
        MsgmcpException.require(value >= low && value <= 9007199254740991L);
        return Json.write(Map.of("expected_version", value));
    }
    private String brand(String connectionId, String brandId, String suffix) {
        MsgmcpException.require(connectionId != null && connectionId.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,127}")
            && brandId != null && brandId.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,12}"));
        return routes.v1("/rcs/connections/" + connectionId + "/brands/" + brandId + suffix);
    }
    // Kakao template trash and restore.
    static KakaoTemplate kakaoTemplate(Map<String,Object> m, String profileId, String state) {
        fields(m, List.of("id", "profile_id", "template_code", "content", "state", "provider_mode", "version"), List.of());
        String id = text(m, "id", 1, 128), profile = Json.string(m, "profile_id");
        Map<String,Object> content = Json.object(m.get("content"));
        fields(content, List.of("name", "body", "category_code"), List.of());
        KakaoTemplateContent projected = new KakaoTemplateContent(text(content, "name", 1, 800),
            text(content, "body", 1, 4096), text(content, "category_code", 1, 32));
        String current = member(m, "state", KAKAO_STATES);
        Results.protocol(id.matches("[!-~]{1,128}") && profile.equals(profileId)
            && (state == null || current.equals(state)));
        return new KakaoTemplate(id, profile, text(m, "template_code", 1, 128), projected, current,
            member(m, "provider_mode", List.of("LIVE", "SYNTHETIC")), num(m, "version", 1, 9007199254740991L));
    }
    static KakaoTemplateTrashPage kakaoTrash(Map<String,Object> m, String profileId, Integer limit) {
        fields(m, List.of("templates"), List.of("next_cursor"));
        List<KakaoTemplate> templates = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "templates", limit == null ? 100 : limit)) {
            templates.add(kakaoTemplate(row, profileId, "DELETED"));
        }
        List<String> ids = templates.stream().map(KakaoTemplate::id).toList();
        unique(ids);
        // The trash read is ordered by template id, so an out-of-order page is drift.
        Results.protocol(ids.equals(ids.stream().sorted().toList()));
        return new KakaoTemplateTrashPage(List.copyOf(templates), optCursor(m, 2048));
    }
    private static String optCursor(Map<String,Object> m, int max) {
        return m.containsKey("next_cursor") ? text(m, "next_cursor", 1, max) : null;
    }
    static KakaoTemplateRestoreResult kakaoRestore(Map<String,Object> m, String profileId, String templateId) {
        fields(m, List.of("status", "effects", "replayed"), List.of("template"));
        String status = member(m, "status", List.of("UNKNOWN", "SUCCEEDED", "REJECTED", "PARTIAL"));
        Map<String,Object> raw = Json.object(m.get("effects"));
        fields(raw, List.of("created", "updated", "review_requested", "review_canceled", "provider_removed",
            "local_removed", "local_restored"), List.of());
        KakaoTemplateEffects effects = new KakaoTemplateEffects(flag(raw, "created"), flag(raw, "updated"),
            flag(raw, "review_requested"), flag(raw, "review_canceled"), flag(raw, "provider_removed"),
            flag(raw, "local_removed"), flag(raw, "local_restored"));
        KakaoTemplate template = null;
        if (m.containsKey("template")) {
            template = kakaoTemplate(Json.object(m.get("template")), profileId, null);
            Results.protocol(template.id().equals(templateId));
        }
        // Success must carry the restored non-deleted template; UNKNOWN claims nothing at all.
        Results.protocol(!status.equals("SUCCEEDED")
            || template != null && effects.localRestored() && !template.state().equals("DELETED"));
        Results.protocol(!status.equals("UNKNOWN") || template == null && !effects.localRestored());
        return new KakaoTemplateRestoreResult(status, template, effects, flag(m, "replayed"));
    }
    // Automation routines and exclusions.
    static AutomationRoutine routine(Map<String,Object> m, String featureKey) {
        fields(m, List.of("feature_key", "enabled", "weekdays", "send_hour", "version"), List.of("sender_id", "body"));
        String key = member(m, "feature_key", FEATURE_KEYS);
        Results.protocol(featureKey == null || key.equals(featureKey));
        return new AutomationRoutine(key, flag(m, "enabled"), optText(m, "sender_id", 128),
            optText(m, "body", 2000), num(m, "weekdays", 1, 127), num(m, "send_hour", 8, 20),
            num(m, "version", 0, 9007199254740991L));
    }
    static AutomationRoutineList routines(Map<String,Object> m) {
        fields(m, List.of("routines"), List.of());
        List<AutomationRoutine> values = new ArrayList<>(3);
        for (Map<String,Object> row : rows(m, "routines", 3)) values.add(routine(row, null));
        Results.protocol(values.size() == 3);
        unique(values.stream().map(AutomationRoutine::featureKey).toList());
        return new AutomationRoutineList(List.copyOf(values));
    }
    static AutomationExclusion exclusion(Map<String,Object> m) {
        fields(m, List.of("exclusion_id", "recipient_mask", "source", "state", "version", "created_at"), List.of());
        String id = text(m, "exclusion_id", 1, 128);
        String mask = Json.string(m, "recipient_mask");
        Results.protocol(id.matches("[A-Za-z0-9_-]+") && mask.matches("\\+[0-9]+\\*{2,}[0-9]{4}"));
        return new AutomationExclusion(id, mask, member(m, "source", List.of("MEMBER", "PUBLIC_TOKEN")),
            member(m, "state", List.of("ACTIVE")), num(m, "version", 1, 9007199254740991L),
            Results.instant(Json.string(m, "created_at")));
    }
    static AutomationExclusionPage exclusions(Map<String,Object> m, AutomationExclusionQuery query) {
        fields(m, List.of("exclusions"), List.of("next_cursor"));
        Integer limit = query == null ? null : query.limit();
        List<AutomationExclusion> values = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "exclusions", limit == null ? 100 : limit)) values.add(exclusion(row));
        unique(values.stream().map(AutomationExclusion::exclusionId).toList());
        return new AutomationExclusionPage(List.copyOf(values), optCursor(m, 512));
    }
    static AutomationExclusionRelease release(Map<String,Object> m, String exclusionId) {
        fields(m, List.of("exclusion_id", "version", "state"), List.of());
        String id = text(m, "exclusion_id", 1, 128);
        Results.protocol(id.equals(exclusionId));
        return new AutomationExclusionRelease(id, num(m, "version", 2, 9007199254740991L),
            member(m, "state", List.of("RELEASED")));
    }
    static AutomationExclusionLink link(Map<String,Object> m) {
        fields(m, List.of("token", "expires_at"), List.of());
        return new AutomationExclusionLink(text(m, "token", 1, 512), Results.instant(Json.string(m, "expires_at")));
    }
    static AutomationPendingPreview preview(Map<String,Object> m, String featureKey) {
        fields(m, List.of("feature_key", "enabled", "pending", "targets"), List.of("next_at"));
        String key = member(m, "feature_key", FEATURE_KEYS);
        List<AutomationTarget> targets = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "targets", 10)) targets.add(target(row));
        unique(targets.stream().map(AutomationTarget::recipientId).toList());
        long pending = num(m, "pending", 0, 10);
        Results.protocol(key.equals(featureKey) && pending == targets.size());
        Instant next = m.containsKey("next_at") ? Results.instant(Json.string(m, "next_at")) : null;
        return new AutomationPendingPreview(key, flag(m, "enabled"), next, pending, List.copyOf(targets));
    }
    private static AutomationTarget target(Map<String,Object> m) {
        fields(m, List.of("recipient_id", "recipient_mask", "decision"), List.of("last_notified_at"));
        String id = text(m, "recipient_id", 1, 128);
        String mask = Json.string(m, "recipient_mask");
        Results.protocol(id.matches("[A-Za-z0-9_-]+") && mask.matches("\\+[0-9]+\\*{2,}[0-9]{4}"));
        return new AutomationTarget(id, mask, member(m, "decision",
            List.of("PENDING", "DISABLED", "EXCLUDED", "RECENTLY_NOTIFIED")),
            m.containsKey("last_notified_at") ? Results.instant(Json.string(m, "last_notified_at")) : null);
    }
}
