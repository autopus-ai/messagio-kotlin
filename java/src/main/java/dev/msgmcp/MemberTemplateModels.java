package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Closed public shapes for the member template families: Kakao template trash and restore, RCS
 * template administration, and automation routines. Provider-opaque members of the RCS DTOs
 * (formatted_string, messagebase_info, detail_info, characters_per_line, combinations) are
 * validated as provider objects but never projected into invented vendor fields, so no provider
 * payload reaches a public type. An optional contract member is null when the server omits it.
 */
public final class MemberTemplateModels {
    private MemberTemplateModels() {}

    // Kakao template trash and restore (KKT01, KKT02).
    public record KakaoTemplateQuery(Integer limit, String cursor) {}
    public record KakaoTemplateContent(String name, String body, String categoryCode) {}
    public record KakaoTemplate(String id, String profileId, String templateCode,
        KakaoTemplateContent content, String state, String providerMode, long version) {}
    public record KakaoTemplateTrashPage(List<KakaoTemplate> templates, String nextCursor) {}
    public record KakaoTemplateEffects(boolean created, boolean updated, boolean reviewRequested,
        boolean reviewCanceled, boolean providerRemoved, boolean localRemoved, boolean localRestored) {}
    /** An UNKNOWN status is durable uncertainty: the template is absent and nothing is retried. */
    public record KakaoTemplateRestoreResult(String status, KakaoTemplate template,
        KakaoTemplateEffects effects, boolean replayed) {}

    // RCS template administration (RTM01-RTM13).
    public record RcsTemplatePageQuery(Integer offset, Integer limit) {}
    public record RcsCommonFormatQuery(String productCode, String cardType, Integer offset, Integer limit) {}
    public record RcsFormQuery(String cardType, String bizCondition, String bizCategory,
        String bizService, Integer offset, Integer limit) {}
    public record RcsTemplateSummary(String id, String name, String formId, String brandId,
        String status, String approvalResult, String groupId, String approvalReason,
        String registerDate, String approvalDate, String updateDate, String registerId, String updateId) {}
    public record RcsTemplatePage(List<RcsTemplateSummary> templates, long offset, long limit, long total) {}
    public record RcsCommonFormatPage(List<RcsTemplateSummary> formats, long offset, long limit, long total) {}
    public record RcsFormPolicy(boolean buttonsAllowed, boolean adHeaderAllowed, boolean adBodyAllowed,
        long cardCount, long maxTitleSize, long maxButtonCount, long maxDescriptionSize, long maxMediaSize) {}
    public record RcsFormGuide(long maxLineCount, long maxDisplayText, long maxDescriptionSize,
        long imageWidth, long imageHeight, String productCardType, String releaseDate, String summary) {}
    public record RcsTemplateFormParam(String param, boolean mandatory, String type, String contentType,
        Long strSize, Long fileSize, String regex, List<String> verification, Long imageWidth,
        Long imageHeight, String couplingId, String inputText, String relationId,
        Boolean setViewAll, Long viewAll) {}
    public record RcsProviderFile(String id, String brandId, String fileName, long width, long height) {}
    public record RcsFormLogo(String id, String fileName, String typeName, Long width, Long height) {}
    public record RcsTemplateDetail(String id, String name, String formId, String brandId, String status,
        String approvalResult, String groupId, String approvalReason, String registerDate,
        String approvalDate, String updateDate, String registerId, String updateId, String productCode,
        String spec, String cardType, String inputText, RcsFormGuide guide, RcsFormPolicy policy,
        List<RcsTemplateFormParam> params, List<RcsProviderFile> files, List<String> attributes) {}
    public record RcsFormSummary(String id, String name, String cardType, List<String> bizConditions,
        String bizCategory, String bizService, String registerDate, String updateDate) {}
    public record RcsFormPage(List<RcsFormSummary> forms, long offset, long limit, long total) {}
    public record RcsFormDetail(String id, String name, String cardType, List<String> bizConditions,
        String bizCategory, String bizService, String registerDate, String updateDate, String productCode,
        String spec, RcsFormPolicy policy, List<RcsTemplateFormParam> params, List<RcsFormLogo> media,
        RcsFormGuide guide) {}
    /** Only the closed cancel and delete arms are expressible without a provider payload. */
    public record RcsTemplateOperationCommand(String operation, String messagebaseId) {}
    /**
     * A submitted operation. UNKNOWN carries no result identifier and no failure: the outcome is
     * genuinely unknown and is resolved only by an authoritative read, never by a client retry.
     */
    public record RcsTemplateOperationAttempt(String attemptId, String status, String operation,
        String brandId, List<String> messagebaseIds, boolean replayed, String failure) {}
    /** Local binding metadata only; remote deletion is never claimed. */
    public record RcsTemplateFileBinding(String id, String brandId, String providerFileId, String digest,
        String mime, long byteCount, long width, long height, String fileName, String status,
        boolean remoteDeletionClaimed) {}

    // Automation routines and exclusions (ATM01-ATM07), and the event intake (ATM08).
    public record AutomationRoutineSetting(boolean enabled, String senderId, String body,
        int weekdays, int sendHour, long expectedVersion) {}
    public record AutomationRoutine(String featureKey, boolean enabled, String senderId, String body,
        long weekdays, long sendHour, long version) {}
    public record AutomationRoutineList(List<AutomationRoutine> routines) {}
    public record AutomationExclusionQuery(Integer limit, String cursor) {}
    public record AutomationExclusion(String exclusionId, String recipientMask, String source,
        String state, long version, Instant createdAt) {}
    public record AutomationExclusionPage(List<AutomationExclusion> exclusions, String nextCursor) {}
    public record AutomationExclusionRelease(String exclusionId, long version, String state) {}
    public record AutomationExclusionLink(String token, Instant expiresAt) {}
    public record AutomationTarget(String recipientId, String recipientMask, String decision,
        Instant lastNotifiedAt) {}
    public record AutomationPendingPreview(String featureKey, boolean enabled, Instant nextAt,
        long pending, List<AutomationTarget> targets) {}
    /** ATM08's request: one inbound unsubscribe event under the producer's own identity. */
    public record AutomationUnsubscribeEvent(String eventId, String recipient, Instant occurredAt) {}
    /**
     * What one delivery did. A replay is a separate member of the hierarchy rather than a flag,
     * so a caller that ignores it does not read a duplicate delivery as fresh work. A refused
     * claim settled nothing, so its settlement and notice are absent.
     */
    public sealed interface AutomationEventOutcome
        permits AutomationEventDelivered, AutomationEventReplayed {
        String eventId();
        String claim();
        String settled();
        String noticeId();
        default boolean replay() { return this instanceof AutomationEventReplayed; }
    }
    public record AutomationEventDelivered(String eventId, String claim, String settled,
        String noticeId) implements AutomationEventOutcome {}
    public record AutomationEventReplayed(String eventId, String claim, String settled,
        String noticeId) implements AutomationEventOutcome {}

    // The declared contract enums and closed field sets, stated beside the shapes they describe.
    static final List<String> FEATURE_KEYS = List.of("BLOCKLIST_REGISTERED", "CONSENT_REGISTERED", "CONSENT_REEXPIRE_2Y");
    static final List<String> EVENT_CLAIMS = List.of("ACCEPTED", "ROUTINE_DISABLED",
        "AUTHORITY_LAPSED", "SENDER_UNUSABLE", "RECIPIENT_FOREIGN", "RECIPIENT_EXCLUDED",
        "RECIPIENT_OFF", "RECENTLY_NOTIFIED");
    static final List<String> EVENT_SETTLEMENTS = List.of("NOTIFIED", "SEND_REFUSED", "OUTCOME_UNKNOWN");
    static final List<String> KAKAO_STATES = List.of("NEED_REVIEW", "IN_REVIEW", "APPROVED", "REJECTED", "DORMANT", "DELETED");
    static final List<String> PRODUCTS = List.of("sms", "lms", "mms", "chat", "tmplt");
    static final List<String> CARD_TYPES = List.of("standalone", "standalone media top", "standalone horizontal",
        "carousel medium", "carousel small", "Highlighted Image n Title", "Highlighted Image", "Thumbnail",
        "SNS", "format", "formatBr");
    static final List<String> BIZ_SERVICES = List.of("\uc2b9\uc778", "\uc785\uae08", "\uc99d\uae08", "\ucd9c\uace0",
        "\uc8fc\ubc29", "\ubc30\uc1a1", "\uc608\uc57d", "\ud68c\uc6d0\uac00\uc785", "\uc778\uc99d");
    static final List<String> RCS_STATUS = List.of("UNKNOWN", "ready", "pause");
    static final List<String> APPROVAL = List.of("UNKNOWN", "\uc800\uc7a5", "\uc2b9\uc778\ub300\uae30",
        "\uac80\uc218\uc2dc\uc791", "\uc2b9\uc778", "\ubc18\ub824", "\ubc18\ub824\ucde8\uc18c",
        "\uc2b9\uc778\uc694\uccad\ucde8\uc18c", "\uc7ac\uc2b9\uc778\uc694\uccad", "\uc2b9\uc778\ub300\uae30(\uc218\uc815)",
        "\uac80\uc218\uc2dc\uc791(\uc218\uc815)", "\ubc18\ub824(\uc218\uc815)", "\uc2b9\uc778\uc644\ub8cc");
    static final List<String> OPERATIONS = List.of("create_v1", "create_v2", "update_v1", "update_v2", "cancel", "delete");
    static final List<String> FAILURES = List.of("parent_unavailable", "template_unavailable", "form_unavailable",
        "form_invalid", "state_conflict", "preparation_failed", "forbidden", "not_found", "file_invalid");
    static final List<String> SUMMARY_REQUIRED = List.of("id", "name", "form_id", "brand_id", "status", "approval_result");
    static final List<String> SUMMARY_OPTIONAL = List.of("group_id", "approval_reason", "register_date",
        "approval_date", "update_date", "register_id", "update_id");
    static final List<String> DETAIL_REQUIRED = List.of("id", "name", "form_id", "brand_id", "status",
        "approval_result", "product_code", "spec", "formatted_string", "guide_info", "policy_info", "params",
        "files", "card_type", "attributes");
    static final List<String> PARAM_OPTIONAL = List.of("content_type", "str_size", "file_size", "regex",
        "verification", "image_width", "image_height", "coupling_id", "input_text", "relation_id", "set_view_all", "view_all");
    static final List<String> FORM_REQUIRED = List.of("id", "name", "card_type", "biz_conditions",
        "biz_category", "biz_service");
}
