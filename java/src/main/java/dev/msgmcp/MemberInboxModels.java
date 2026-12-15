package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public value types for the account-owned notice inbox (INB01-INB06). A notice is declared as a
 * choice of three closed shapes, so each is projected as its own record behind one sealed
 * interface: the operator-only category and workspace have nowhere to land on a recipient or
 * support-reply notice.
 */
public final class MemberInboxModels {
    private MemberInboxModels() {}

    /** The discriminated notice. `readAt` is optional on both shapes and is null when absent. */
    public sealed interface Notice {
        String notificationId();
        String kind();
        long templateVersion();
        String title();
        String body();
        Instant createdAt();
        Instant readAt();
    }

    /** The account-scoped notice raised when a new alert recipient is registered. */
    public record RecipientNotice(String notificationId, long templateVersion, String title,
        String body, Instant createdAt, Instant readAt) implements Notice {
        @Override public String kind() { return "recipient_registered"; }
    }

    /** An operator broadcast; only this shape carries a category and a workspace. */
    public record OperatorNotice(String notificationId, long templateVersion, String category,
        String workspaceId, String title, String body, Instant createdAt, Instant readAt)
        implements Notice {
        @Override public String kind() { return "operator_notice"; }
    }

    /**
     * Raised once when an operator answers one of the account's support inquiries; a replayed
     * reply raises none. This kind has no archive relation, so INB06 refuses it as unavailable.
     */
    public record SupportReplyNotice(String notificationId, long templateVersion, String title,
        String body, Instant createdAt, Instant readAt) implements Notice {
        @Override public String kind() { return "support_reply_notice"; }
    }

    /** INB01: one bounded page and the unread count of that page only. */
    public record NoticePage(List<Notice> notifications, String nextCursor, long pageUnreadCount) {
        public NoticePage { notifications = List.copyOf(notifications); }
    }

    /** INB01 query. Both members are optional and are omitted from the URL when absent. */
    public record NoticeQuery(Integer limit, String cursor) {}

    /** INB04 body: the caller's own cutoff token and an optional page anchor. */
    public record ReadAllInput(String cutoffNotificationId, String beforeNotificationId) {}

    /** INB04: `nextBeforeNotificationId` is null when the declared JSON null says no further page. */
    public record ReadAllResult(long markedCount, String nextBeforeNotificationId) {}

    /** INB05: the stored cutoff, null when the declared JSON null says none is recorded. */
    public record NoticeCutoff(String cutoffNotificationId) {}
}
