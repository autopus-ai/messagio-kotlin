package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberReservationModels.*;

/**
 * Projections for the reservation, split and repeat families. A member this client does not declare is ignored and never projected (forward compatibility).
 * A missing required field or an out-of-enum value is a protocol failure, never a coerced or
 * defaulted value.
 */
final class MemberReservationResults {
    private MemberReservationResults() {}

    private static final Set<String> TYPES = Set.of("SMS", "LMS", "AUTO");
    private static final Set<String> CLASSES = Set.of("TRANSACTIONAL", "ADVERTISEMENT");
    static final Set<String> RESERVATION_STATES =
        Set.of("WAITING", "DISPATCHING", "COMPLETED", "CANCELLED", "FAILED", "PARTIAL");
    private static final Set<String> ITEM_STATES = Set.of("PENDING", "ACCEPTED", "FAILED", "CANCELLED");
    private static final Set<String> DELIVERY_STATES = Set.of("accepted", "dispatching",
        "provider_accepted", "sent", "delivered", "failed", "delivery_unknown");
    private static final Set<String> FAILURE_CODES = Set.of("schedule_expired", "authority_invalid",
        "invalid_data", "sender_not_approved", "recipient_suppressed", "policy_denied",
        "insufficient_funds", "retry_exhausted", "content_blocked",
        "content_hold_failed");
    private static final Set<String> HEADER_REQUIRED = Set.of("reservation_id", "state", "version",
        "requested_type", "classification", "scheduled_at", "due_at", "created_at", "pii_state",
        "total_count", "pending_count", "accepted_count", "failed_count", "cancelled_count");
    private static final Set<String> HEADER_ALL = union(HEADER_REQUIRED, Set.of("terminal_at"));
    private static final Set<String> DETAIL_ALL =
        union(HEADER_ALL, Set.of("items", "items_next_cursor", "content"));
    private static final Set<String> ITEM_ALL = Set.of("ordinal", "state", "recipient_mask",
        "message_id", "delivery_state", "failure_code");
    private static final Set<String> GROUP_REQUIRED = Set.of("group_id", "requested_type",
        "classification", "batch_size", "interval_minutes", "total_count", "batch_count",
        "first_at", "state", "version");
    private static final Set<String> GROUP_ALL = union(GROUP_REQUIRED, Set.of("waiting_batches", "batches"));
    private static final Set<String> BATCH_REQUIRED =
        Set.of("ordinal", "scheduled_at", "target_count", "state", "version");
    private static final Set<String> BATCH_ALL = union(BATCH_REQUIRED, Set.of("reservation_id"));
    private static final Set<String> PLAN_REQUIRED = Set.of("plan_id", "origin_reservation_id",
        "unit", "interval", "count", "deny_night", "first_at", "state", "version");
    private static final Set<String> PLAN_ALL = union(PLAN_REQUIRED, Set.of("waiting_rounds", "rounds"));
    private static final Set<String> ROUND_REQUIRED = Set.of("ordinal", "scheduled_at", "state", "version");
    private static final Set<String> ROUND_ALL = union(ROUND_REQUIRED, Set.of("reservation_id"));

    private static Set<String> union(Set<String> left, Set<String> right) {
        Set<String> all = new java.util.LinkedHashSet<>(left);
        all.addAll(right);
        return Set.copyOf(all);
    }
    /** Every required member is present; an undeclared member is ignored. */
    private static void closed(Map<String,Object> m, Set<String> required, Set<String> all) {
        Results.protocol(m.keySet().containsAll(required));
    }
    private static String optionalIdentifier(Map<String,Object> m, String key) {
        if (!m.containsKey(key)) return null;
        String value = Json.string(m, key);
        Results.protocol(MemberResults.identifier(value));
        return value;
    }
    private static String optionalCursor(Map<String,Object> m, String key) {
        if (!m.containsKey(key)) return null;
        String value = Json.string(m, key);
        Results.protocol(!value.isEmpty() && value.length() <= 512 && value.matches("[!-~]+"));
        return value;
    }
    private static Instant optionalInstant(Map<String,Object> m, String key) {
        return m.containsKey(key) ? Results.instant(Json.string(m, key)) : null;
    }
    private static long bounded(Map<String,Object> m, String key, long min, long max) {
        long value = Json.number(m, key);
        Results.protocol(value >= min && value <= max);
        return value;
    }
    private static String enumeration(Map<String,Object> m, String key, Set<String> allowed) {
        String value = Json.string(m, key);
        Results.protocol(allowed.contains(value));
        return value;
    }
    private static List<Object> array(Map<String,Object> m, String key, int max) {
        if (!(m.get(key) instanceof List<?> list)) throw MsgmcpException.protocol();
        Results.protocol(list.size() <= max);
        return List.copyOf(list);
    }

    private static ReservationHeader headerFields(Map<String,Object> m) {
        String id = Json.string(m, "reservation_id");
        Results.protocol(MemberResults.identifier(id));
        long version = bounded(m, "version", 1, 9007199254740991L);
        String pii = enumeration(m, "pii_state", Set.of("LIVE", "ERASED"));
        return new ReservationHeader(id, enumeration(m, "state", RESERVATION_STATES), version,
            enumeration(m, "requested_type", TYPES), enumeration(m, "classification", CLASSES),
            Results.instant(Json.string(m, "scheduled_at")), Results.instant(Json.string(m, "due_at")),
            Results.instant(Json.string(m, "created_at")), optionalInstant(m, "terminal_at"), pii,
            bounded(m, "total_count", 1, 1000), bounded(m, "pending_count", 0, 1000),
            bounded(m, "accepted_count", 0, 1000), bounded(m, "failed_count", 0, 1000),
            bounded(m, "cancelled_count", 0, 1000));
    }
    static ReservationHeader header(Map<String,Object> m) {
        closed(m, HEADER_REQUIRED, HEADER_ALL);
        return headerFields(m);
    }
    // The advertised bounds are plain integers plus one timezone-qualified wall-clock window.
    // They are carried verbatim: absent is absent and nothing here is defaulted by the client.
    private static ReservationScheduleBounds scheduleBounds(Object value) {
        Map<String,Object> m = Json.object(value);
        Set<String> all = Set.of("minimum_lead_ms", "maximum_horizon_ms", "change_deadline_ms",
            "expiry_ms", "maximum_split_batches", "split_default_batch_size",
            "split_default_interval_minutes", "night_window");
        closed(m, all, all);
        Map<String,Object> window = Json.object(m.get("night_window"));
        closed(window, Set.of("timezone", "start", "end"), Set.of("timezone", "start", "end"));
        String zone = Json.string(window, "timezone");
        String start = Json.string(window, "start"), end = Json.string(window, "end");
        String clock = "([01][0-9]|2[0-3]):[0-5][0-9]";
        Results.protocol(!zone.isEmpty() && start.matches(clock) && end.matches(clock));
        return new ReservationScheduleBounds(
            bounded(m, "minimum_lead_ms", 0, Long.MAX_VALUE),
            bounded(m, "maximum_horizon_ms", 1, Long.MAX_VALUE),
            bounded(m, "change_deadline_ms", 0, Long.MAX_VALUE),
            bounded(m, "expiry_ms", 1, Long.MAX_VALUE),
            bounded(m, "maximum_split_batches", 1, Long.MAX_VALUE),
            bounded(m, "split_default_batch_size", 1, Long.MAX_VALUE),
            bounded(m, "split_default_interval_minutes", 0, Long.MAX_VALUE),
            new ReservationNightWindow(zone, start, end));
    }
    static ReservationPage page(Map<String,Object> m) {
        closed(m, Set.of("reservations", "schedule_bounds"),
            Set.of("reservations", "schedule_bounds", "next_cursor"));
        List<ReservationHeader> headers = new ArrayList<>();
        for (Object value : array(m, "reservations", 100)) headers.add(header(Json.object(value)));
        return new ReservationPage(List.copyOf(headers), optionalCursor(m, "next_cursor"),
            scheduleBounds(m.get("schedule_bounds")));
    }
    private static ReservationItem item(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("ordinal", "state"), ITEM_ALL);
        String mask = null;
        if (m.containsKey("recipient_mask")) {
            mask = Json.string(m, "recipient_mask");
            Results.protocol(mask.matches("\\*{8}[0-9]{4}"));
        }
        String delivery = m.containsKey("delivery_state")
            ? enumeration(m, "delivery_state", DELIVERY_STATES) : null;
        String failure = m.containsKey("failure_code")
            ? enumeration(m, "failure_code", FAILURE_CODES) : null;
        return new ReservationItem(bounded(m, "ordinal", 1, 1000),
            enumeration(m, "state", ITEM_STATES), mask, optionalIdentifier(m, "message_id"),
            delivery, failure);
    }
    static ReservationDetail detail(Map<String,Object> m) {
        closed(m, union(HEADER_REQUIRED, Set.of("items")), DETAIL_ALL);
        List<ReservationItem> items = new ArrayList<>();
        for (Object value : array(m, "items", 100)) items.add(item(value));
        ReservationContent content = null;
        if (m.containsKey("content")) {
            Map<String,Object> c = Json.object(m.get("content"));
            closed(c, Set.of("sender_id", "body"), Set.of("sender_id", "title", "body"));
            String sender = Json.string(c, "sender_id");
            Results.protocol(MemberResults.identifier(sender));
            content = new ReservationContent(sender,
                c.containsKey("title") ? Json.string(c, "title") : null, Json.string(c, "body"));
        }
        return new ReservationDetail(headerFields(m), List.copyOf(items),
            optionalCursor(m, "items_next_cursor"), content);
    }

    private static ReservationSplitBatch batch(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, BATCH_REQUIRED, BATCH_ALL);
        return new ReservationSplitBatch(bounded(m, "ordinal", 1, 52),
            Results.instant(Json.string(m, "scheduled_at")), bounded(m, "target_count", 1, 1000),
            enumeration(m, "state", Set.of("WAITING", "DISPATCHED", "CANCELLED")),
            optionalIdentifier(m, "reservation_id"), bounded(m, "version", 1, 9007199254740991L));
    }
    static ReservationSplitGroup group(Map<String,Object> m) {
        closed(m, GROUP_REQUIRED, GROUP_ALL);
        String id = Json.string(m, "group_id");
        Results.protocol(MemberResults.identifier(id));
        List<ReservationSplitBatch> batches = null;
        if (m.containsKey("batches")) {
            List<ReservationSplitBatch> collected = new ArrayList<>();
            for (Object value : array(m, "batches", 52)) collected.add(batch(value));
            batches = List.copyOf(collected);
        }
        Long waiting = m.containsKey("waiting_batches") ? bounded(m, "waiting_batches", 0, 52) : null;
        return new ReservationSplitGroup(id, enumeration(m, "requested_type", TYPES),
            enumeration(m, "classification", CLASSES), bounded(m, "batch_size", 1, 1000),
            bounded(m, "interval_minutes", 0, 1440), bounded(m, "total_count", 1, 1000),
            bounded(m, "batch_count", 1, 52), Results.instant(Json.string(m, "first_at")),
            enumeration(m, "state", Set.of("ACTIVE", "CANCELLED")),
            bounded(m, "version", 1, 9007199254740991L), waiting, batches);
    }
    static ReservationSplitGroupPage groups(Map<String,Object> m) {
        closed(m, Set.of("groups"), Set.of("groups", "next_cursor"));
        List<ReservationSplitGroup> collected = new ArrayList<>();
        for (Object value : array(m, "groups", 100)) collected.add(group(Json.object(value)));
        return new ReservationSplitGroupPage(List.copyOf(collected), optionalCursor(m, "next_cursor"));
    }

    private static ReservationRepeatRound round(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, ROUND_REQUIRED, ROUND_ALL);
        return new ReservationRepeatRound(bounded(m, "ordinal", 1, 52),
            Results.instant(Json.string(m, "scheduled_at")),
            enumeration(m, "state", Set.of("WAITING", "DISPATCHED", "CANCELLED")),
            optionalIdentifier(m, "reservation_id"), bounded(m, "version", 1, 9007199254740991L));
    }
    static ReservationRepeatPlan plan(Map<String,Object> m) {
        closed(m, PLAN_REQUIRED, PLAN_ALL);
        String id = Json.string(m, "plan_id");
        String origin = Json.string(m, "origin_reservation_id");
        Results.protocol(MemberResults.identifier(id) && MemberResults.identifier(origin)
            && m.get("deny_night") instanceof Boolean);
        List<ReservationRepeatRound> rounds = null;
        if (m.containsKey("rounds")) {
            List<ReservationRepeatRound> collected = new ArrayList<>();
            for (Object value : array(m, "rounds", 52)) collected.add(round(value));
            rounds = List.copyOf(collected);
        }
        Long waiting = m.containsKey("waiting_rounds") ? bounded(m, "waiting_rounds", 0, 52) : null;
        return new ReservationRepeatPlan(id, origin, enumeration(m, "unit", Set.of("DAY", "WEEK", "MONTH")),
            bounded(m, "interval", 1, 52), bounded(m, "count", 1, 52), (Boolean) m.get("deny_night"),
            Results.instant(Json.string(m, "first_at")),
            enumeration(m, "state", Set.of("ACTIVE", "CANCELLED")),
            bounded(m, "version", 1, 9007199254740991L), waiting, rounds);
    }
    static ReservationRepeatPlanPage plans(Map<String,Object> m) {
        closed(m, Set.of("plans"), Set.of("plans", "next_cursor"));
        List<ReservationRepeatPlan> collected = new ArrayList<>();
        for (Object value : array(m, "plans", 100)) collected.add(plan(Json.object(value)));
        return new ReservationRepeatPlanPage(List.copyOf(collected), optionalCursor(m, "next_cursor"));
    }

    /**
     * DSH01: all six reservation states are always reported, so an idle state reads as zero and
     * a missing state is drift. The two waiting counts appear only with their capability.
     */
    static ReservationDashboard dashboard(Map<String,Object> m) {
        Set<String> required = Set.of("day", "state_counts", "scheduled_today", "pending_today");
        closed(m, required, union(required, Set.of("waiting_repeat_rounds", "waiting_split_batches")));
        Results.protocol(m.get("state_counts") instanceof Map<?,?>);
        Map<String,Object> raw = Json.object(m.get("state_counts"));
        Results.protocol(raw.keySet().containsAll(RESERVATION_STATES));
        Map<String,Long> counts = new java.util.LinkedHashMap<>();
        for (String state : RESERVATION_STATES) counts.put(state, Json.number(raw, state));
        return new ReservationDashboard(Results.instant(Json.string(m, "day")), counts,
            Json.number(m, "scheduled_today"), Json.number(m, "pending_today"),
            m.containsKey("waiting_repeat_rounds") ? Json.number(m, "waiting_repeat_rounds") : null,
            m.containsKey("waiting_split_batches") ? Json.number(m, "waiting_split_batches") : null);
    }
}
