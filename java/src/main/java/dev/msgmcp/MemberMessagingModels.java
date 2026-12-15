package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public inputs and projections for the member message-group and saved-text routes. An optional
 * field the server omitted is null here; nothing is defaulted on the way out or on the way in.
 */
public final class MemberMessagingModels {
    private MemberMessagingModels() {}

    /** One recipient of an immediate group; variables are the per-recipient substitutions. */
    public record MessageGroupRecipient(String recipient, Map<String,String> variables) {}

    /**
     * MGR01 request. The mode is the contract constant NORMAL and is not a caller choice. Exactly
     * one of recipients and audienceSnapshotId names who the group is sent to.
     */
    public record MessageGroupCreateInput(String senderId, String requestedType, String classification,
        String title, String body, List<MessageGroupRecipient> recipients, String audienceSnapshotId) {
        /** A group addressed to a direct recipient list, the form that predates audience snapshots. */
        public MessageGroupCreateInput(String senderId, String requestedType, String classification,
                String title, String body, List<MessageGroupRecipient> recipients) {
            this(senderId, requestedType, classification, title, body, recipients, null);
        }
    }

    /**
     * MGR01 and MGR05 acceptance. {@code replayed} is true when the server answered the caller's
     * repeated idempotency key with 200 instead of the declared 202.
     */
    public record MessageGroupAcceptance(String messageGroupId, String state, long version,
        long totalCount, Instant acceptedAt, boolean replayed) {}

    /** MGR02 filters. Every field is optional and only a supplied field is sent. */
    public record MessageGroupQuery(Integer limit, String cursor, String state, Instant from, Instant until) {}

    /** The shared group header carried by the list and by the detail read. */
    public record MessageGroupHeader(String reservationId, String state, long version, String requestedType,
        String classification, Instant scheduledAt, Instant dueAt, Instant createdAt, Instant terminalAt,
        String piiState, long totalCount, long pendingCount, long acceptedCount, long failedCount,
        long cancelledCount) {}

    public record MessageGroupPage(List<MessageGroupHeader> messageGroups, String nextCursor) {}

    /** MGR03 item paging. */
    public record MessageGroupItemQuery(Integer itemLimit, String itemCursor) {}

    public record MessageGroupItem(long ordinal, String state, String recipientMask, String messageId,
        String deliveryState, String failureCode) {}

    public record MessageGroupContent(String senderId, String title, String body) {}

    public record MessageGroupDetail(MessageGroupHeader header, List<MessageGroupItem> items,
        String itemsNextCursor, MessageGroupContent content) {}

    /** MGR04: the editable composition of the source group, with no recipient data. */
    public record MessageGroupResendSource(String sourceGroupId, long sourceVersion, String senderId,
        String requestedType, String classification, String title, String body, List<String> variableNames) {}

    /** MGR05 selection: kind ALL or FAILED carries no ordinals, kind ORDINALS carries them. */
    public record MessageGroupResendSelection(String kind, List<Long> ordinals) {}

    public record MessageGroupResendInput(long sourceVersion, MessageGroupResendSelection selection,
        String senderId, String requestedType, String classification, String title, String body) {}

    /** MGR06 paging. */
    public record MessageGroupFailedQuery(Integer limit, String cursor) {}

    public record MessageGroupFailedRecipient(long ordinal, String recipientMask, String failureCode,
        String messageId, String deliveryState) {}

    public record MessageGroupFailedPage(String reservationId, long failedCount,
        List<MessageGroupFailedRecipient> recipients, String nextCursor) {}

    /** MGR07: where one message sits inside its owning group. */
    public record MessageGroupContext(String reservationId, long ordinal, String itemState,
        String recipientMask, String deliveryState, String failureCode) {}

    /** One stored failure reason of a group and how many of its recipients carry it. */
    public record MessageGroupFailureReason(String failureCode, long count) {}

    /**
     * MGR09: a group's failures counted by reason, ascending by code. {@code suppressedCount} is the
     * recipient_suppressed count, the recipients the suppression policy excluded without charge.
     */
    public record MessageGroupFailureSummary(String reservationId, long failedCount, long suppressedCount,
        List<MessageGroupFailureReason> reasons) {
        public MessageGroupFailureSummary { reasons = List.copyOf(reasons); }
    }

    /** A stored composition. {@code replayed} mirrors the server's replay flag. */
    public record SavedText(String savedTextId, String name, String requestedType, String content,
        long version, List<String> media, boolean replayed) {}

    public record SavedTextPage(List<SavedText> savedTexts, String nextCursor) {}

    /** R06 request: every field is required and media carries at most one asset identifier. */
    public record SavedTextCreateInput(String name, String requestedType, String content, List<String> media) {}

    /**
     * R09 request: a null field is left untouched, so at least one of name, requestedType, content
     * or media must be supplied together with the expected version.
     */
    public record SavedTextUpdateInput(String name, String requestedType, String content,
        List<String> media, long expectedVersion) {}

    /** R07 paging. */
    public record SavedTextQuery(Integer limit, String cursor) {}

    /**
     * The Alimtalk history query. The window is required; status, limit and after-id are
     * optional and are omitted from the URL when absent.
     */
    public record AlimtalkQuery(java.time.Instant from, java.time.Instant to, String status,
        Integer limit, String afterId) {}

    /** One accepted Alimtalk message. The recipient is only ever seen as its declared mask. */
    public record AlimtalkMessage(String messageId, String status, String recipientMask,
        java.time.Instant acceptedAt) {}

    /** One bounded page of Alimtalk history; the cursor is present only when more rows exist. */
    public record AlimtalkMessagePage(List<AlimtalkMessage> messages, String nextAfterId) {
        public AlimtalkMessagePage { messages = List.copyOf(messages); }
    }
}
