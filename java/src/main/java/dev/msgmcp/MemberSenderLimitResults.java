package dev.msgmcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberSenderLimitModels.*;

/**
 * Projections for head 93. A member this client does not declare is ignored and never projected (forward compatibility). A row whose
 * {@code exceeded} flag disagrees with its own counts: a body claiming 등록 6 against 한도 4 with
 * the flag off is a protocol failure: it would leave a caller choosing which half to believe.
 *
 * The exceeded state is projected into its own case rather than smoothed. Nothing here clamps a
 * count to a ceiling, because the regulation's own outcome for an existing holder is that the
 * numbers stay and no further one is admitted.
 */
final class MemberSenderLimitResults {
    private MemberSenderLimitResults() {}
    private static final Set<String> ROW_FIELDS = Set.of("number_type", "limit", "registered",
        "recorded_headcount", "granted_excess", "exceeded");
    private static final Set<String> BOARD_FIELDS = Set.of("scope", "subject_id", "branch",
        "rows");
    private static final Set<String> REQUEST_REQUIRED = Set.of("workspace_id", "request_id",
        "kind", "subject_type", "subject_id", "state", "version", "raised_by", "raised_at");
    private static final Set<String> REQUEST_FIELDS = Set.of("workspace_id", "request_id", "kind",
        "subject_type", "subject_id", "subject_fence", "subject_version", "proposal", "state",
        "version", "raised_by", "raised_at", "assignee_id", "outcome", "decided_at");

    private static SenderLimitRow row(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(ROW_FIELDS)
            && m.get("exceeded") instanceof Boolean);
        SenderNumberType type = switch (Json.string(m, "number_type")) {
            case "MOBILE" -> SenderNumberType.MOBILE;
            case "LANDLINE" -> SenderNumberType.LANDLINE;
            default -> throw MsgmcpException.protocol();
        };
        long limit = Json.number(m, "limit");
        long registered = Json.number(m, "registered");
        long headcount = Json.number(m, "recorded_headcount");
        long excess = Json.number(m, "granted_excess");
        boolean exceeded = (Boolean) m.get("exceeded");
        Results.protocol(exceeded == registered > limit);
        return exceeded
            ? new ExceededLimitRow(type, limit, registered, headcount, excess)
            : new WithinLimitRow(type, limit, registered, headcount, excess);
    }

    static SenderLimitBoard board(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(BOARD_FIELDS)
            && m.get("rows") instanceof List<?>);
        String branch = Json.string(m, "branch");
        Results.protocol(!branch.isEmpty() && branch.length() <= 32
            && Json.string(m, "subject_id").length() <= 128);
        LimitScope scope = switch (Json.string(m, "scope")) {
            case "account" -> LimitScope.ACCOUNT;
            case "company_registration" -> LimitScope.COMPANY_REGISTRATION;
            default -> throw MsgmcpException.protocol();
        };
        List<?> raw = (List<?>) m.get("rows");
        // 무선 and 유선 are separated by contract: two rows of one type would make one ceiling
        // invisible behind the other.
        Results.protocol(raw.size() == 2);
        List<SenderLimitRow> rows = new ArrayList<>();
        for (Object one : raw) rows.add(row(one));
        Results.protocol(rows.getFirst().numberType() != rows.getLast().numberType());
        return new SenderLimitBoard(scope, Json.string(m, "subject_id"), branch, rows);
    }

    static SenderLimitRequest request(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(REQUEST_REQUIRED));
        String kind = Json.string(m, "kind");
        String state = Json.string(m, "state");
        long version = Json.number(m, "version");
        // NUMBER_LIMIT is the only kind a member may raise here; deciding stays operator-only.
        Results.protocol(kind.equals("NUMBER_LIMIT") && !state.isEmpty() && version >= 1
            && MemberResults.identifier(Json.string(m, "request_id")));
        String outcome = m.containsKey("outcome") ? Json.string(m, "outcome") : null;
        Results.protocol(outcome == null || outcome.isEmpty() || outcome.equals("APPROVED")
            || outcome.equals("REJECTED"));
        return new SenderLimitRequest(Json.string(m, "workspace_id"),
            Json.string(m, "request_id"), kind, Json.string(m, "subject_type"),
            Json.string(m, "subject_id"), state, version, Json.string(m, "raised_by"),
            Results.instant(Json.string(m, "raised_at")), outcome);
    }
}
