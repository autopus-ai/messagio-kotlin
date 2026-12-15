package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberInboxModels.*;

/**
 * Projections for the account inbox. A member this client does not declare is ignored and never projected (forward compatibility).
 * The inbox declares its own timestamp spelling with
 * exactly six fractional digits, so a looser RFC3339 answer is refused rather than accepted.
 */
final class MemberInboxResults {
    private MemberInboxResults() {}

    static final String ID = "[A-Za-z0-9][A-Za-z0-9_-]{0,127}";
    private static final String TIME =
        "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{6}Z";
    private static final Set<String> CATEGORIES =
        Set.of("GENERAL", "NOTICE", "REPORT", "AUTHENTICATION", "CONTACTS", "POINT");
    private static final Set<String> RECIPIENT_REQUIRED = Set.of("notification_id", "kind",
        "template_version", "title", "body", "created_at");
    private static final Set<String> OPERATOR_REQUIRED = Set.of("notification_id", "kind",
        "template_version", "category", "workspace_id", "title", "body", "created_at");

    private static void closed(Map<String,Object> m, Set<String> required) {
        Results.protocol(m.keySet().containsAll(required));
    }
    private static Instant time(Map<String,Object> m, String key) {
        String value = Json.string(m, key);
        Results.protocol(value.matches(TIME));
        return Results.instant(value);
    }
    private static Instant optionalTime(Map<String,Object> m, String key) {
        return m.containsKey(key) ? time(m, key) : null;
    }
    private static void text(String title, String body) {
        Results.protocol(!title.isEmpty() && title.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 140
            && !body.isEmpty() && body.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 2000);
    }

    static Notice notice(Object value) {
        Map<String,Object> m = Json.object(value);
        String kind = Json.string(m, "kind");
        String title, body;
        // The recipient and support-reply shapes share one closed field set and differ only by
        // kind, so one branch reads both rather than two that would drift apart.
        if (kind.equals("recipient_registered") || kind.equals("support_reply_notice")) {
            closed(m, RECIPIENT_REQUIRED);
            Results.protocol(Json.string(m, "notification_id").matches(ID)
                && Json.number(m, "template_version") == 1);
            title = Json.string(m, "title");
            body = Json.string(m, "body");
            text(title, body);
            String id = Json.string(m, "notification_id");
            Instant created = time(m, "created_at"), read = optionalTime(m, "read_at");
            return kind.equals("recipient_registered")
                ? new RecipientNotice(id, 1, title, body, created, read)
                : new SupportReplyNotice(id, 1, title, body, created, read);
        }
        Results.protocol(kind.equals("operator_notice"));
        closed(m, OPERATOR_REQUIRED);
        String category = Json.string(m, "category");
        Results.protocol(Json.string(m, "notification_id").matches("notice_[0-9a-f]{32}")
            && Json.number(m, "template_version") == 1 && CATEGORIES.contains(category)
            && Json.string(m, "workspace_id").matches("[!-~]{1,128}"));
        title = Json.string(m, "title");
        body = Json.string(m, "body");
        text(title, body);
        return new OperatorNotice(Json.string(m, "notification_id"), 1, category,
            Json.string(m, "workspace_id"), title, body, time(m, "created_at"),
            optionalTime(m, "read_at"));
    }

    static Notice single(Map<String,Object> m) {
        Results.protocol(m.containsKey("notification"));
        return notice(m.get("notification"));
    }

    static NoticePage page(Map<String,Object> m, NoticeQuery query) {
        Results.protocol(m.keySet().containsAll(Set.of("notifications", "page_unread_count")));
        Results.protocol(m.get("notifications") instanceof List<?>);
        List<?> rows = (List<?>) m.get("notifications");
        int limit = query == null || query.limit() == null ? 100 : query.limit();
        long unread = Json.number(m, "page_unread_count");
        Results.protocol(rows.size() <= Math.min(limit, 100) && unread <= 100);
        String cursor = null;
        if (m.containsKey("next_cursor")) {
            cursor = Json.string(m, "next_cursor");
            Results.protocol(cursor.matches(ID));
        }
        List<Notice> notices = new ArrayList<>(rows.size());
        for (Object row : rows) notices.add(notice(row));
        return new NoticePage(notices, cursor, unread);
    }

    /** A declared nullable cursor: a JSON null means no further page and is not an absent field. */
    private static String nullableId(Map<String,Object> m, String key, String pattern) {
        Results.protocol(m.containsKey(key));
        Object value = m.get(key);
        if (value == null) return null;
        Results.protocol(value instanceof String text && text.matches(pattern));
        return (String) value;
    }

    static ReadAllResult readAll(Map<String,Object> m) {
        Results.protocol(m.containsKey("marked_count"));
        long marked = Json.number(m, "marked_count");
        Results.protocol(marked <= 100);
        return new ReadAllResult(marked, nullableId(m, "next_before_notification_id", ID));
    }

    static NoticeCutoff cutoff(Map<String,Object> m) {
        return new NoticeCutoff(nullableId(m, "cutoff_notification_id",
            ID + "|inb49_[A-Za-z0-9_-]{1,1018}"));
    }
}
