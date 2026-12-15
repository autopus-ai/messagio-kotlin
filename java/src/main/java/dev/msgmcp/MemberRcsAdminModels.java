package dev.msgmcp;

import java.util.List;

/**
 * Public types for head 73: brand-scoped RCS chatbot administration (RCA01-RCA03, RCA05), the
 * per-brand template fallback (RCA06, RCA07), the brand layouts (RCA08-RCA10) and the four daily
 * statistics aggregates (RCA11).
 *
 * {@link ChatbotState} is our eleven-value vocabulary and a superset of the provider's seven:
 * the four update-phase labels and UNKNOWN are states we persist and the provider never reports.
 * {@link ChatbotState#of} refuses an unrecognised status rather than coercing it to UNKNOWN,
 * because coercing would record a chatbot as having no state when the provider stated one nobody
 * understood.
 *
 * {@link ChatbotAvailability} is three-way on purpose: an id held by another corporation is
 * refused for a different reason than one this corporation already holds.
 *
 * {@link LayoutSurface#rulesFetched()} is the inert-validation state: while it is false no
 * provider rule has been fetched and every arrangement is admitted unchecked.
 *
 * {@link TemplateFallback#advertising()} is the fail-closed decision: an absent sender flag
 * means the send is advertising, and the raw flag is kept beside it.
 *
 * An absent optional member is null.
 */
public final class MemberRcsAdminModels {
    private MemberRcsAdminModels() {}

    /** The eleven chatbot states, each with the wire label the provider and we exchange. */
    public enum ChatbotState {
        UNKNOWN("UNKNOWN", false),
        SAVED("저장", true),
        PENDING("승인대기", true),
        REVIEWING("검수시작", true),
        APPROVED("승인", true),
        REJECTED("반려", true),
        REVIEWED("검수완료", true),
        UPDATE_PENDING("승인대기(수정)", false),
        UPDATE_REVIEWING("검수시작(수정)", false),
        UPDATE_REJECTED("반려(수정)", false),
        UPDATE_REVIEWED("검수완료(수정)", true);
        private final String wire;
        private final boolean providerReported;
        ChatbotState(String wire, boolean providerReported) {
            this.wire = wire;
            this.providerReported = providerReported;
        }
        /** The label as it travels. */
        public String wire() { return wire; }
        /** Whether the provider itself ever reports this state; seven of the eleven do. */
        public boolean providerReported() { return providerReported; }
        /** Maps one wire label into our vocabulary, refusing anything outside it. */
        public static ChatbotState of(String raw) {
            for (ChatbotState state : values()) if (state.wire.equals(raw)) return state;
            throw MsgmcpException.protocol();
        }
    }

    /** The three-way answer of the id-availability check. It is deliberately not a boolean. */
    public enum ChatbotAvailability { NOT_REGISTERED, REGISTERED_TO_US, REGISTERED_ELSEWHERE }

    /** The chatbot service kind. */
    public enum ChatbotService { a2p, chat }

    /** How a chatbot answers an inbound message. */
    public enum ChatbotReplyMode { NONE, AUTO, AGENT }

    /** A menu node is a branch or a leaf. */
    public enum MenuType { MENU, ITEM }

    /** What tapping a menu node does. */
    public enum MenuActionType { NONE, URL, DIAL, MAP, CALENDAR, COMPOSE, CLIPBOARD, POSTBACK }

    /** The SMS family an RCS fallback may use. */
    public enum FallbackMessageType { SMS, LMS, MMS }

    /** Where a layout component sits. */
    public enum LayoutSlot { HEADER, BODY, FOOTER }

    /** The four daily brand-scoped aggregates. */
    public enum StatisticKind { DELIVERY, BUTTON_CLICK, MENU_CLICK, PROFILE_EXPOSURE }

    /** One row of the persistent menu tree. A null parent is a root. */
    public record MenuNode(String postbackId, String parentId, MenuType type, String title,
        int order, MenuActionType actionType, String actionValue) {}

    /**
     * One chatbot as an administrator states it. Approval is not a member: it belongs to the
     * provider, and the state it reports arrives back on {@link Chatbot}.
     */
    public record ChatbotForm(ChatbotService service, String name, ChatbotReplyMode replyMode,
        String description, Boolean displayEnabled, Boolean inputEnabled, Boolean safetyChecked,
        String agencyId, String webhookUrl, String profileMediaUrl, String backgroundMediaUrl,
        List<MenuNode> menu) {
        /** The minimal form: a service, a name and a reply mode. */
        public static ChatbotForm of(ChatbotService service, String name,
                ChatbotReplyMode replyMode) {
            return new ChatbotForm(service, name, replyMode, null, null, null, null, null, null,
                null, null, null);
        }
    }

    /** One stored chatbot, carrying the state the provider reported. */
    public record Chatbot(String id, String brandId, ChatbotState state, ChatbotService service,
        String name, String description, String approvalReason, String registerDate,
        String updateDate, String approvalDate) {}

    /** One page of chatbots. */
    public record ChatbotPage(List<Chatbot> chatbots, long offset, long limit, long total) {}

    /** The paging window. The floor and ceiling are the operator's, so neither is restated. */
    public record AdminPageQuery(Integer offset, int limit) {}

    /** The unsubscribe pair. Both halves are required by the provider's payload. */
    public record BlockCall(String numberOf080, String pinNumber) {}

    /**
     * The stored fallback. {@code isAd} is the raw flag; {@code advertising} is the decision.
     * {@code advertisingCompliance} is the server's judgement of the advertising label, on the
     * same three elements a Kakao fallback is judged by, and is never derived here.
     */
    public record TemplateFallback(String brandId, String messagebaseId,
        FallbackMessageType messageType, String from, String title, String message,
        List<String> images, String advertiserName, BlockCall blockCall, Boolean isAd,
        boolean advertising, Models.AdvertisingCompliance advertisingCompliance) {}

    /** The fallback to store. A null {@code isAd} travels omitted and so means advertising. */
    public record TemplateFallbackInput(FallbackMessageType messageType, String from,
        String message, String advertiserName, BlockCall blockCall, String title,
        List<String> images, Boolean isAd) {}

    /** One page of a brand's fallbacks. */
    public record FallbackPage(List<TemplateFallback> fallbacks, long offset, long limit,
        long total) {}

    /** One arranged component. {@code button} is the provider's classification, carried. */
    public record LayoutComponent(String componentId, String groupComponentId, LayoutSlot slot,
        boolean button) {}

    /** One brand layout with its usage toggle. */
    public record Layout(String layoutId, String productCode, String name,
        List<LayoutComponent> components, boolean inUse) {}

    /** The layout to save. The layout id is the path's, never the body's. */
    public record LayoutInput(String productCode, String name, List<LayoutComponent> components,
        boolean inUse) {}

    /** The layout surface with the inert-validation state it publishes. */
    public record LayoutSurface(List<Layout> layouts, boolean rulesFetched) {}

    /** One aggregate query. The dates are the provider's yyyymmdd form. */
    public record StatisticQuery(String startDate, String endDate, String groupId,
        String chatbotId) {}

    /** One daily row. Both provider sentinels below are carried unchanged. */
    public record StatisticRow(String statDate, String brandId, String chatbotId, String groupId,
        String messagebaseId, String reactionType, long cardNumber, Long deliveredCount,
        Long displayedCount, Long clickCount) {}

    /** One aggregate read. */
    public record StatisticPage(StatisticKind kind, List<StatisticRow> rows) {}

    /** The provider's sentinel for a template it could not identify. Never rewritten. */
    public static final String UNIDENTIFIED_TEMPLATE = "NA";

    /** The provider's sentinel for a card it could not identify. Never rewritten. */
    public static final long UNIDENTIFIED_CARD = 0;
}
