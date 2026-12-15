package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberVoucherModels.*;

/**
 * Projections for the member voucher surface. An undeclared field is ignored; a missing required one,
 * a remainder larger than the lot it came from, or a bucket that claims to behave like
 * purchased balance is a protocol failure rather than a silently reinterpreted value. No amount
 * is rescaled here.
 */
final class MemberVoucherResults {
    private MemberVoucherResults() {}
    static final String CODE = "[A-Z0-9]{12}";
    /** The declared per-lot ceiling. A bucket holds many lots, so its balance is not bounded by it. */
    private static final long LOT_CEILING = 10000000L;
    private static final Set<String> COUPON_REQUIRED = Set.of("code", "voucher_id", "state");
    private static final Set<String> COUPON_FIELDS = Set.of("code", "voucher_id", "state", "used_at");
    private static final Set<String> LOT_FIELDS = Set.of("id", "reason", "amount_krw",
        "remaining_krw", "expires_at", "expired");
    private static final Set<String> CREDIT_REQUIRED = Set.of("workspace_id", "balance_krw",
        "refundable", "spends_first", "lots");
    private static final Set<String> CREDIT_FIELDS = Set.of("workspace_id", "balance_krw",
        "refundable", "spends_first", "lots", "next_expiry_at");

    private static void fields(Map<String,Object> m, Set<String> required, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(required));
    }

    private static boolean flag(Map<String,Object> m, String key) {
        Results.protocol(m.get(key) instanceof Boolean);
        return (Boolean) m.get(key);
    }

    private static Instant optionalInstant(Map<String,Object> m, String key) {
        Object value = m.get(key);
        if (value == null) return null;
        Results.protocol(value instanceof String);
        return Results.timestamp((String) value);
    }

    static VoucherCoupon coupon(Map<String,Object> m) {
        fields(m, COUPON_REQUIRED, COUPON_FIELDS);
        String code = Json.string(m, "code");
        Results.protocol(code.matches(CODE));
        String voucherId = Json.string(m, "voucher_id");
        Results.protocol(MemberResults.identifier(voucherId));
        VoucherCouponState state;
        try {
            state = VoucherCouponState.valueOf(Json.string(m, "state"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        return new VoucherCoupon(code, voucherId, state, optionalInstant(m, "used_at"));
    }

    static GrantedCredit grantedCredit(Map<String,Object> m) {
        fields(m, CREDIT_REQUIRED, CREDIT_FIELDS);
        String workspace = Json.string(m, "workspace_id");
        Results.protocol(MemberResults.identifier(workspace));
        // The two rules that separate this bucket from purchased balance are not negotiable: a
        // server reporting either differently is describing something this client cannot model.
        Results.protocol(!flag(m, "refundable") && flag(m, "spends_first"));
        Object rows = m.get("lots");
        Results.protocol(rows == null || rows instanceof List<?>);
        List<GrantedCreditLot> lots = new ArrayList<>();
        // An empty bucket is serialised as a null array; it is the same absence as an empty one.
        if (rows != null) for (Object row : (List<?>) rows) lots.add(lot(Json.object(row)));
        return new GrantedCredit(workspace, Json.number(m, "balance_krw"), List.copyOf(lots),
            optionalInstant(m, "next_expiry_at"));
    }

    private static GrantedCreditLot lot(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(LOT_FIELDS));
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id));
        GrantedCreditReason reason;
        try {
            reason = GrantedCreditReason.valueOf(Json.string(m, "reason"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        long amount = Json.number(m, "amount_krw");
        long remaining = Json.number(m, "remaining_krw");
        Results.protocol(amount <= LOT_CEILING && remaining <= amount);
        return new GrantedCreditLot(id, reason, amount, remaining,
            Results.timestamp(Json.string(m, "expires_at")), flag(m, "expired"));
    }
}
