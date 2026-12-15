package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberMessagingModels.*;

/** Projections for the message-group and saved-text routes; an undeclared member is ignored. */
final class MemberMessagingResults {
    private MemberMessagingResults() {}
    private static final List<String> GROUP_STATES =
        List.of("WAITING", "DISPATCHING", "COMPLETED", "CANCELLED", "FAILED", "PARTIAL");
    private static final List<String> ITEM_STATES = List.of("PENDING", "ACCEPTED", "FAILED", "CANCELLED");
    private static final List<String> TYPES = List.of("SMS", "LMS", "MMS", "AUTO");
    private static final List<String> CLASSIFICATIONS = List.of("TRANSACTIONAL", "ADVERTISEMENT");
    private static final Set<String> HEADER_REQUIRED = Set.of("reservation_id", "state", "version",
        "requested_type", "classification", "scheduled_at", "due_at", "created_at", "pii_state",
        "total_count", "pending_count", "accepted_count", "failed_count", "cancelled_count");

    /** Rejects a missing required member; an undeclared member is ignored. */
    static void closed(Map<String,Object> m, Set<String> required, Set<String> optional) {
        Results.protocol(m.keySet().containsAll(required));
    }
    private static String optional(Map<String,Object> m, String key) {
        return m.containsKey(key) ? Json.string(m, key) : null;
    }
    private static Instant optionalTime(Map<String,Object> m, String key) {
        return m.containsKey(key) ? Results.instant(Json.string(m, key)) : null;
    }
    private static String mask(Map<String,Object> m) {
        String value = optional(m, "recipient_mask");
        Results.protocol(value == null || value.matches("\\*{8}[0-9]{4}"));
        return value;
    }
    private static long ordinal(Map<String,Object> m) {
        long value = Json.number(m, "ordinal");
        Results.protocol(value >= 1 && value <= 1000);
        return value;
    }
    private static String cursor(Map<String,Object> m, String key) {
        String value = optional(m, key);
        if (value != null) Results.protocol(!value.isEmpty() && value.length() <= 512);
        return value;
    }

    static MessageGroupAcceptance acceptance(Transport.JsonResponse response, int declared) {
        Map<String,Object> m = response.body();
        closed(m, Set.of("message_group_id", "state", "version", "total_count", "accepted_at"), Set.of());
        String state = Json.string(m, "state");
        long version = Json.number(m, "version"), total = Json.number(m, "total_count");
        Results.protocol(GROUP_STATES.contains(state) && version >= 1 && total >= 1 && total <= 1000
            && !Json.string(m, "message_group_id").isEmpty());
        return new MessageGroupAcceptance(Json.string(m, "message_group_id"), state, version, total,
            Results.instant(Json.string(m, "accepted_at")), response.status() != declared);
    }

    static MessageGroupHeader header(Map<String,Object> m, Set<String> extra) {
        closed(m, HEADER_REQUIRED, extra);
        String state = Json.string(m, "state"), type = Json.string(m, "requested_type");
        String classification = Json.string(m, "classification"), pii = Json.string(m, "pii_state");
        Results.protocol(GROUP_STATES.contains(state) && TYPES.contains(type)
            && CLASSIFICATIONS.contains(classification) && (pii.equals("LIVE") || pii.equals("ERASED")));
        long total = Json.number(m, "total_count");
        Results.protocol(MemberResults.identifier(Json.string(m, "reservation_id"))
            && Json.number(m, "version") >= 1 && total >= 1 && total <= 1000);
        return new MessageGroupHeader(Json.string(m, "reservation_id"), state, Json.number(m, "version"),
            type, classification, Results.instant(Json.string(m, "scheduled_at")),
            Results.instant(Json.string(m, "due_at")), Results.instant(Json.string(m, "created_at")),
            optionalTime(m, "terminal_at"), pii, total, Json.number(m, "pending_count"),
            Json.number(m, "accepted_count"), Json.number(m, "failed_count"), Json.number(m, "cancelled_count"));
    }

    static MessageGroupPage page(Map<String,Object> m) {
        closed(m, Set.of("message_groups"), Set.of("next_cursor"));
        List<MessageGroupHeader> headers = new ArrayList<>();
        for (Object entry : array(m, "message_groups", 100)) headers.add(header(Json.object(entry), Set.of("terminal_at")));
        return new MessageGroupPage(List.copyOf(headers), cursor(m, "next_cursor"));
    }

    private static List<?> array(Map<String,Object> m, String key, int max) {
        Results.protocol(m.get(key) instanceof List<?> list && list.size() <= max);
        List<?> list = (List<?>) m.get(key);
        return list;
    }

    static MessageGroupDetail detail(Map<String,Object> m) {
        MessageGroupHeader head = header(m, Set.of("terminal_at", "items", "items_next_cursor", "content"));
        Results.protocol(m.containsKey("items"));
        List<MessageGroupItem> items = new ArrayList<>();
        for (Object entry : array(m, "items", 100)) items.add(item(Json.object(entry)));
        MessageGroupContent content = null;
        if (m.containsKey("content")) {
            Map<String,Object> c = Json.object(m.get("content"));
            closed(c, Set.of("sender_id", "body"), Set.of("title"));
            Results.protocol(MemberResults.identifier(Json.string(c, "sender_id")));
            content = new MessageGroupContent(Json.string(c, "sender_id"), optional(c, "title"), Json.string(c, "body"));
        }
        return new MessageGroupDetail(head, List.copyOf(items), cursor(m, "items_next_cursor"), content);
    }

    private static MessageGroupItem item(Map<String,Object> m) {
        closed(m, Set.of("ordinal", "state"),
            Set.of("recipient_mask", "message_id", "delivery_state", "failure_code"));
        String state = Json.string(m, "state");
        Results.protocol(ITEM_STATES.contains(state));
        String delivery = optional(m, "delivery_state");
        Results.protocol(delivery == null || Inputs.STATES.contains(delivery));
        String id = optional(m, "message_id");
        Results.protocol(id == null || MemberResults.identifier(id));
        return new MessageGroupItem(ordinal(m), state, mask(m), id, delivery, optional(m, "failure_code"));
    }

    static MessageGroupResendSource resendSource(Map<String,Object> m, String sourceGroupId) {
        closed(m, Set.of("source_group_id", "source_version", "sender_id", "requested_type",
            "classification", "body", "variable_names"), Set.of("title"));
        String type = Json.string(m, "requested_type"), classification = Json.string(m, "classification");
        long version = Json.number(m, "source_version");
        Results.protocol(Json.string(m, "source_group_id").equals(sourceGroupId)
            && version >= 1 && TYPES.contains(type) && CLASSIFICATIONS.contains(classification)
            && MemberResults.identifier(Json.string(m, "sender_id")));
        List<String> names = new ArrayList<>();
        for (Object entry : array(m, "variable_names", 16)) {
            Results.protocol(entry instanceof String name && !name.isEmpty() && name.length() <= 32);
            names.add((String) entry);
        }
        Results.protocol(names.size() == Set.copyOf(names).size());
        return new MessageGroupResendSource(Json.string(m, "source_group_id"), version,
            Json.string(m, "sender_id"), type, classification, optional(m, "title"),
            Json.string(m, "body"), List.copyOf(names));
    }

    static MessageGroupFailedPage failed(Map<String,Object> m, String reservationId) {
        closed(m, Set.of("reservation_id", "failed_count", "recipients"), Set.of("next_cursor"));
        long count = Json.number(m, "failed_count");
        Results.protocol(Json.string(m, "reservation_id").equals(reservationId) && count <= 1000);
        List<MessageGroupFailedRecipient> recipients = new ArrayList<>();
        for (Object entry : array(m, "recipients", 100)) {
            Map<String,Object> r = Json.object(entry);
            closed(r, Set.of("ordinal", "failure_code"),
                Set.of("recipient_mask", "message_id", "delivery_state"));
            String code = Json.string(r, "failure_code");
            Results.protocol(!code.isEmpty() && code.length() <= 64);
            String id = optional(r, "message_id");
            Results.protocol(id == null || MemberResults.identifier(id));
            recipients.add(new MessageGroupFailedRecipient(ordinal(r), mask(r), code, id,
                optional(r, "delivery_state")));
        }
        return new MessageGroupFailedPage(Json.string(m, "reservation_id"), count,
            List.copyOf(recipients), cursor(m, "next_cursor"));
    }

    static MessageGroupContext context(Map<String,Object> m) {
        closed(m, Set.of("reservation_id", "ordinal", "item_state"),
            Set.of("recipient_mask", "delivery_state", "failure_code"));
        String state = Json.string(m, "item_state");
        Results.protocol(ITEM_STATES.contains(state)
            && MemberResults.identifier(Json.string(m, "reservation_id")));
        return new MessageGroupContext(Json.string(m, "reservation_id"), ordinal(m), state, mask(m),
            optional(m, "delivery_state"), optional(m, "failure_code"));
    }

    static SavedText savedText(Map<String,Object> m, boolean replayable) {
        closed(m, Set.of("saved_text_id", "name", "requested_type", "content", "version", "media"),
            replayable ? Set.of("replayed") : Set.of());
        String type = Json.string(m, "requested_type");
        Results.protocol(TYPES.contains(type) && Json.number(m, "version") >= 1
            && MemberResults.identifier(Json.string(m, "saved_text_id"))
            && !Json.string(m, "name").isEmpty() && !Json.string(m, "content").isEmpty());
        List<String> media = new ArrayList<>();
        for (Object entry : array(m, "media", 1)) {
            Results.protocol(entry instanceof String asset && asset.matches("[!-~]{1,128}"));
            media.add((String) entry);
        }
        Object replayed = m.get("replayed");
        Results.protocol(replayed == null || replayed instanceof Boolean);
        return new SavedText(Json.string(m, "saved_text_id"), Json.string(m, "name"), type,
            Json.string(m, "content"), Json.number(m, "version"), List.copyOf(media),
            Boolean.TRUE.equals(replayed));
    }

    static SavedTextPage savedTexts(Map<String,Object> m) {
        closed(m, Set.of("saved_texts"), Set.of("next_cursor"));
        List<SavedText> items = new ArrayList<>();
        for (Object entry : array(m, "saved_texts", 100)) items.add(savedText(Json.object(entry), false));
        return new SavedTextPage(List.copyOf(items), cursor(m, "next_cursor"));
    }

    /** The Alimtalk history page: the recipient is only ever the declared seven-star mask. */
    static AlimtalkMessagePage alimtalk(Map<String,Object> m, AlimtalkQuery query) {
        closed(m, Set.of("messages"), Set.of("next_after_id"));
        Results.protocol(m.get("messages") instanceof List<?>);
        List<?> rows = (List<?>) m.get("messages");
        int limit = query == null || query.limit() == null ? 50 : query.limit();
        Results.protocol(rows.size() <= Math.min(limit, 100));
        String next = optional(m, "next_after_id");
        Results.protocol(next == null || next.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,127}"));
        List<AlimtalkMessage> messages = new ArrayList<>(rows.size());
        for (Object row : rows) {
            Map<String,Object> item = Json.object(row);
            closed(item, Set.of("message_id", "status", "recipient_mask", "accepted_at"), Set.of());
            String status = Json.string(item, "status");
            Results.protocol(Inputs.STATES.contains(status)
                && Json.string(item, "message_id").matches("[A-Za-z0-9][A-Za-z0-9_-]{0,127}")
                && Json.string(item, "recipient_mask").matches("\\*{7}[0-9]{4}"));
            messages.add(new AlimtalkMessage(Json.string(item, "message_id"), status,
                Json.string(item, "recipient_mask"), Results.instant(Json.string(item, "accepted_at"))));
        }
        return new AlimtalkMessagePage(messages, next);
    }
}
