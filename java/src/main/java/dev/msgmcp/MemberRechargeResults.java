package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberRechargeModels.*;

/**
 * Projections for the member auto-recharge surface. An undeclared member is ignored; a missing
 * required one, a value outside the adopted bounds or a state paired with a retry instant it cannot have
 * is a protocol failure rather than a silently defaulted value. No amount is rescaled here.
 */
final class MemberRechargeResults {
    private MemberRechargeResults() {}
    static final long MINIMUM_FLOOR = 1000L;
    static final long MINIMUM_CEILING = 5000000L;
    static final long CHARGE_FLOOR = 100000L;
    static final long CHARGE_CEILING = 5000000L;
    private static final long MAX_VERSION = 9007199254740991L;
    private static final Set<String> SETTING_FIELDS = Set.of("status", "suspend_reason",
        "minimum_balance_krw", "charge_amount_krw", "charging", "version");
    private static final Set<String> ATTEMPT_FIELDS = Set.of("id", "retry_group", "attempt_count",
        "order_id", "payment_method_id", "charge_amount_krw", "state", "provider_result_code",
        "provider_result_message", "provider_trade_id", "next_attempt_at", "created_at");

    private static void fields(Map<String,Object> m, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(declared));
    }
    private static long bounded(Map<String,Object> m, String key, long low, long high) {
        long value = Json.number(m, key);
        Results.protocol(value >= low && value <= high);
        return value;
    }
    private static String text(Map<String,Object> m, String key, int max) {
        String value = Json.string(m, key);
        Results.protocol(value.length() <= max);
        return value;
    }

    static AutoRechargeSetting setting(Map<String,Object> m) {
        fields(m, SETTING_FIELDS);
        AutoRechargeStatus status;
        try {
            status = AutoRechargeStatus.valueOf(Json.string(m, "status"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        String rawReason = Json.string(m, "suspend_reason");
        AutoRechargeSuspendReason reason;
        if (rawReason.isEmpty()) {
            reason = AutoRechargeSuspendReason.NONE;
        } else {
            try {
                reason = AutoRechargeSuspendReason.valueOf(rawReason);
            } catch (IllegalArgumentException e) {
                throw MsgmcpException.protocol();
            }
            Results.protocol(reason != AutoRechargeSuspendReason.NONE);
        }
        // A suspension states its reason, and only a suspension carries one.
        Results.protocol((status == AutoRechargeStatus.SUSPENDED)
            == (reason != AutoRechargeSuspendReason.NONE));
        Results.protocol(m.get("charging") instanceof Boolean);
        return new AutoRechargeSetting(status, reason,
            bounded(m, "minimum_balance_krw", MINIMUM_FLOOR, MINIMUM_CEILING),
            bounded(m, "charge_amount_krw", CHARGE_FLOOR, CHARGE_CEILING),
            (Boolean) m.get("charging"), bounded(m, "version", 0, MAX_VERSION));
    }

    static AutoRechargeAttemptPage attempts(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(Set.of("attempts")));
        Results.protocol(m.get("attempts") instanceof List<?> list && list.size() <= 100);
        List<AutoRechargeAttempt> rows = new ArrayList<>();
        for (Object row : (List<?>) m.get("attempts")) rows.add(attempt(Json.object(row)));
        return new AutoRechargeAttemptPage(List.copyOf(rows));
    }

    private static AutoRechargeAttempt attempt(Map<String,Object> m) {
        fields(m, ATTEMPT_FIELDS);
        long count = bounded(m, "attempt_count", 1, 9);
        AutoRechargeAttemptDetail detail = new AutoRechargeAttemptDetail(
            identifier(m, "id"), identifier(m, "retry_group"), (int) count,
            identifier(m, "order_id"), identifier(m, "payment_method_id"),
            bounded(m, "charge_amount_krw", CHARGE_FLOOR, CHARGE_CEILING),
            text(m, "provider_result_code", 64), text(m, "provider_result_message", 512),
            text(m, "provider_trade_id", 128), Results.timestamp(Json.string(m, "created_at")));
        Object next = m.get("next_attempt_at");
        String state = Json.string(m, "state");
        // Only a refused debit schedules another one; any other state carrying a next attempt is
        // a shape this client refuses to describe rather than quietly reinterpret.
        if (state.equals("FAILED")) {
            if (next == null) return new AutoRechargeAttemptExhausted(detail);
            Results.protocol(next instanceof String);
            Instant at = Results.timestamp((String) next);
            return new AutoRechargeAttemptRetrying(detail, at);
        }
        Results.protocol(next == null);
        return switch (state) {
            case "PENDING" -> new AutoRechargeAttemptOpen(detail);
            case "SUCCEEDED" -> new AutoRechargeAttemptSucceeded(detail);
            case "CREDIT_FAILED" -> new AutoRechargeAttemptCreditFailed(detail);
            default -> throw MsgmcpException.protocol();
        };
    }

    private static String identifier(Map<String,Object> m, String key) {
        String value = Json.string(m, key);
        Results.protocol(MemberResults.identifier(value));
        return value;
    }
}
