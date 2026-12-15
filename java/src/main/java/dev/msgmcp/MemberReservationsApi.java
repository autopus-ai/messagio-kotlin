package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberReservationModels.*;

/**
 * The member reservation families: plain reservations (RSV01-RSV06), split dispatch groups
 * (SPL01-SPL05) and repeat dispatch plans (RPT01-RPT05). Every mutation carries the caller's own
 * idempotency key and the caller's expected version; none is minted or defaulted here.
 */
public final class MemberReservationsApi {
    private static final long MAX_VERSION = 9007199254740991L;
    private final MemberRoutes routes;
    MemberReservationsApi(MemberRoutes routes) { this.routes = routes; }

    private String reservations() { return routes.v1("/reservations"); }
    private String reservation(String id) { return reservations() + "/" + Inputs.segment(id); }
    private String groups() { return routes.v1("/reservation-split-groups"); }
    private String group(String id) { return groups() + "/" + Inputs.segment(id); }
    private String plans() { return routes.v1("/reservation-repeat-plans"); }
    private String plan(String id) { return plans() + "/" + Inputs.segment(id); }

    /** The contract bounds a batch or round ordinal at 52; a padded spelling never leaves here. */
    private static String ordinal(int value) {
        MsgmcpException.require(value >= 1 && value <= 52);
        return Integer.toString(value);
    }
    private static String page(Integer limit, String cursor, String limitName, String cursorName) {
        Map<String,String> values = new LinkedHashMap<>();
        if (limit != null) {
            MsgmcpException.require(limit >= 1 && limit <= 100);
            values.put(limitName, Integer.toString(limit));
        }
        if (cursor != null) {
            MsgmcpException.require(cursor.length() <= 512);
            Inputs.visible(cursor, 512);
            values.put(cursorName, cursor);
        }
        return Inputs.query(values);
    }
    private static String cas(long expectedVersion) {
        MsgmcpException.require(expectedVersion >= 1 && expectedVersion <= MAX_VERSION);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", expectedVersion);
        return Json.write(body);
    }
    private static String identifier(String value) {
        MsgmcpException.require(value != null && MemberResults.identifier(value));
        return value;
    }
    private static List<Object> recipients(List<ReservationRecipient> list) {
        MsgmcpException.require(list != null && !list.isEmpty() && list.size() <= 1000);
        List<Object> encoded = new ArrayList<>(list.size());
        for (ReservationRecipient recipient : list) {
            MsgmcpException.require(recipient != null && recipient.recipient() != null
                && !recipient.recipient().isEmpty());
            Map<String,Object> target = new LinkedHashMap<>();
            target.put("recipient", recipient.recipient());
            if (recipient.variables() != null) {
                Map<String,Object> variables = new LinkedHashMap<>();
                recipient.variables().forEach((key, value) -> {
                    MsgmcpException.require(key != null && value != null);
                    variables.put(key, value);
                });
                target.put("variables", variables);
            }
            encoded.add(target);
        }
        return encoded;
    }
    private static void content(Map<String,Object> body, String senderId, String requestedType,
            String classification, String title, String text) {
        MsgmcpException.require(List.of("SMS", "LMS", "AUTO").contains(requestedType));
        MsgmcpException.require(List.of("TRANSACTIONAL", "ADVERTISEMENT").contains(classification));
        MsgmcpException.require(text != null && !text.isEmpty());
        body.put("sender_id", identifier(senderId));
        body.put("requested_type", requestedType);
        body.put("mode", "NORMAL");
        body.put("classification", classification);
        if (title != null) body.put("title", title);
        body.put("body", text);
    }

    /** RSV01. Exactly one of a direct recipient list or an audience snapshot is sent. */
    public ReservationHeader createReservation(ReservationCreateInput input, String idempotencyKey) {
        MsgmcpException.require(input != null);
        Inputs.visible(idempotencyKey, 128);
        Map<String,Object> body = new LinkedHashMap<>();
        content(body, input.senderId(), input.requestedType(), input.classification(),
            input.title(), input.body());
        MsgmcpException.require(input.scheduledAt() != null);
        body.put("scheduled_at", Inputs.time(input.scheduledAt()));
        MsgmcpException.require((input.recipients() == null) != (input.audienceSnapshotId() == null));
        if (input.recipients() != null) body.put("recipients", recipients(input.recipients()));
        else body.put("audience_snapshot_id", identifier(input.audienceSnapshotId()));
        return MemberReservationResults.header(routes.accept(reservations(), "POST",
            Json.write(body), idempotencyKey, 1048576, 201).body());
    }

    /** RSV02. */
    public ReservationPage listReservations(ReservationQuery query) {
        String suffix = "";
        if (query != null) {
            suffix = page(query.limit(), query.cursor(), "limit", "cursor");
            if (query.state() != null) {
                MsgmcpException.require(
                    MemberReservationResults.RESERVATION_STATES.contains(query.state()));
                suffix += (suffix.isEmpty() ? "?" : "&") + "state=" + Inputs.encode(query.state());
            }
        }
        return MemberReservationResults.page(routes.read(reservations() + suffix));
    }

    /** RSV03. */
    public ReservationDetail getReservation(String reservationId, ReservationItemQuery query) {
        String suffix = query == null ? ""
            : page(query.itemLimit(), query.itemCursor(), "item_limit", "item_cursor");
        return MemberReservationResults.detail(routes.read(reservation(reservationId) + suffix));
    }

    /** RSV04. */
    public ReservationHeader cancelReservation(String reservationId, long expectedVersion,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return MemberReservationResults.header(routes.mutate(reservation(reservationId) + "/cancel",
            "POST", cas(expectedVersion), idempotencyKey, 200));
    }

    /** RSV05. The route declares 202: the dispatch is accepted, not delivered. */
    public ReservationHeader dispatchReservationNow(String reservationId, long expectedVersion,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return MemberReservationResults.header(routes.mutate(
            reservation(reservationId) + "/dispatch-now", "POST", cas(expectedVersion),
            idempotencyKey, 202));
    }

    /** RSV06. The reschedule body is the CAS version plus the new schedule. */
    public ReservationHeader rescheduleReservation(String reservationId, long expectedVersion,
            java.time.Instant scheduledAt, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(expectedVersion >= 1 && expectedVersion <= MAX_VERSION
            && scheduledAt != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", expectedVersion);
        body.put("scheduled_at", Inputs.time(scheduledAt));
        return MemberReservationResults.header(routes.mutate(
            reservation(reservationId) + "/reschedule", "POST", Json.write(body), idempotencyKey, 200));
    }

    /** SPL01. */
    public ReservationSplitGroup createSplitGroup(ReservationSplitCreateInput input,
            String idempotencyKey) {
        MsgmcpException.require(input != null);
        Inputs.visible(idempotencyKey, 128);
        Map<String,Object> body = new LinkedHashMap<>();
        content(body, input.senderId(), input.requestedType(), input.classification(),
            input.title(), input.body());
        MsgmcpException.require(input.batchSize() >= 1 && input.batchSize() <= 1000
            && input.intervalMinutes() >= 0 && input.intervalMinutes() <= 1440
            && input.firstAt() != null);
        body.put("recipients", recipients(input.recipients()));
        body.put("batch_size", (long) input.batchSize());
        body.put("interval_minutes", (long) input.intervalMinutes());
        body.put("first_at", Inputs.time(input.firstAt()));
        return MemberReservationResults.group(routes.accept(groups(), "POST", Json.write(body),
            idempotencyKey, 1048576, 201).body());
    }

    /** SPL02. */
    public ReservationSplitGroupPage listSplitGroups(Integer limit, String cursor) {
        return MemberReservationResults.groups(
            routes.read(groups() + page(limit, cursor, "limit", "cursor")));
    }

    /** SPL03. */
    public ReservationSplitGroup getSplitGroup(String groupId) {
        return MemberReservationResults.group(routes.read(group(groupId)));
    }

    /** SPL04. */
    public ReservationSplitGroup cancelSplitGroup(String groupId, long expectedVersion,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return MemberReservationResults.group(routes.mutate(group(groupId) + "/cancel", "POST",
            cas(expectedVersion), idempotencyKey, 200));
    }

    /** SPL05. One waiting batch of the group is cancelled by its ordinal. */
    public ReservationSplitGroup cancelSplitBatch(String groupId, int batchOrdinal,
            long expectedVersion, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        String url = group(groupId) + "/batches/" + ordinal(batchOrdinal) + "/cancel";
        return MemberReservationResults.group(
            routes.mutate(url, "POST", cas(expectedVersion), idempotencyKey, 200));
    }

    /** RPT01. */
    public ReservationRepeatPlan createRepeatPlan(ReservationRepeatCreateInput input,
            String idempotencyKey) {
        MsgmcpException.require(input != null && input.interval() >= 1 && input.interval() <= 52
            && input.count() >= 1 && input.count() <= 52 && input.firstAt() != null
            && List.of("DAY", "WEEK", "MONTH").contains(input.unit()));
        Inputs.visible(idempotencyKey, 128);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("origin_reservation_id", identifier(input.originReservationId()));
        body.put("unit", input.unit());
        body.put("interval", (long) input.interval());
        body.put("count", (long) input.count());
        if (input.denyNight() != null) body.put("deny_night", input.denyNight());
        body.put("first_at", Inputs.time(input.firstAt()));
        return MemberReservationResults.plan(routes.accept(plans(), "POST", Json.write(body),
            idempotencyKey, 16384, 201).body());
    }

    /** RPT02. */
    public ReservationRepeatPlanPage listRepeatPlans(Integer limit, String cursor) {
        return MemberReservationResults.plans(
            routes.read(plans() + page(limit, cursor, "limit", "cursor")));
    }

    /** RPT03. */
    public ReservationRepeatPlan getRepeatPlan(String planId) {
        return MemberReservationResults.plan(routes.read(plan(planId)));
    }

    /** RPT04. */
    public ReservationRepeatPlan cancelRepeatPlan(String planId, long expectedVersion,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return MemberReservationResults.plan(routes.mutate(plan(planId) + "/cancel", "POST",
            cas(expectedVersion), idempotencyKey, 200));
    }

    /** RPT05. One waiting round of the plan is cancelled by its ordinal. */
    public ReservationRepeatPlan cancelRepeatRound(String planId, int roundOrdinal,
            long expectedVersion, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        String url = plan(planId) + "/rounds/" + ordinal(roundOrdinal) + "/cancel";
        return MemberReservationResults.plan(
            routes.mutate(url, "POST", cas(expectedVersion), idempotencyKey, 200));
    }

    /** DSH01: the read-only scheduling summary of one Korean day. */
    public ReservationDashboard reservationDashboard() {
        return MemberReservationResults.dashboard(routes.read(routes.v1("/reservation-dashboard")));
    }
}
