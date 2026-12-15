package dev.msgmcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberMessagingModels.*;

/**
 * The two outcome reads around an immediate message group (MGR08, MGR09): the current rates an
 * estimate is confirmed from before acceptance, and the failure summary afterwards, which counts
 * the recipients the suppression policy excluded. Neither read spends anything or carries a key.
 */
public final class MemberMessageGroupOutcomesApi {
    private final MemberRoutes routes;
    MemberMessageGroupOutcomesApi(MemberRoutes routes) { this.routes = routes; }

    private String groups(String suffix) { return routes.v1("/message-groups" + suffix); }

    /**
     * MGR08: the workspace's current unit rates in the same closed catalogue shape the customer
     * rates read answers, so one projection refuses the same malformed catalogue.
     */
    public Map<String,Object> rates() {
        return Results.pricing(routes.read(groups("/rates")));
    }

    /**
     * MGR09: one group's failures by reason. An answer whose reasons are unordered, or whose counts
     * do not add up to the failed and suppressed counts, is refused, so a summary never disagrees
     * with the group it describes.
     */
    public MessageGroupFailureSummary failureSummary(String reservationId) {
        Map<String,Object> m = routes.read(groups("/" + Inputs.segment(reservationId) + "/failure-summary"));
        MemberMessagingResults.closed(m, Set.of("reservation_id", "failed_count", "suppressed_count", "reasons"),
            Set.of());
        long failed = Json.number(m, "failed_count"), suppressed = Json.number(m, "suppressed_count");
        Results.protocol(Json.string(m, "reservation_id").equals(reservationId)
            && failed >= 0 && failed <= 1000 && suppressed >= 0 && suppressed <= 1000
            && m.get("reasons") instanceof List<?> rows && rows.size() <= 64);
        List<MessageGroupFailureReason> reasons = new ArrayList<>();
        long total = 0, counted = 0;
        String previous = "";
        for (Object entry : (List<?>) m.get("reasons")) {
            Map<String,Object> r = Json.object(entry);
            MemberMessagingResults.closed(r, Set.of("failure_code", "count"), Set.of());
            String code = Json.string(r, "failure_code");
            long count = Json.number(r, "count");
            // Strictly ascending by code, so a repeated reason is drift as well as an unordered one.
            Results.protocol(!code.isEmpty() && code.length() <= 64 && code.compareTo(previous) > 0
                && count >= 1 && count <= 1000);
            previous = code;
            total += count;
            if (code.equals("recipient_suppressed")) counted = count;
            reasons.add(new MessageGroupFailureReason(code, count));
        }
        Results.protocol(total == failed && counted == suppressed);
        return new MessageGroupFailureSummary(reservationId, failed, suppressed, reasons);
    }
}
