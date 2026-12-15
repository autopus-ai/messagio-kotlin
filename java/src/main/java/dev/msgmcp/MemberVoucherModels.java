package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for the member half of the voucher surface (VPR01, VPR02): redeeming a coupon
 * code the member already holds, and reading the granted-credit bucket.
 *
 * Amounts. The contract states every amount as an integer number of won. KRW has no subunit, so
 * that integer is already the minor unit: it stays a long and is never converted, rescaled or
 * rounded anywhere in this client.
 *
 * Nothing here mints a voucher, deactivates one, or touches a promotion. Those are operator
 * routes, unreachable from a member session, and none is invented.
 */
public final class MemberVoucherModels {
    private MemberVoucherModels() {}

    /** The stored coupon state. INACTIVE is an operator withdrawal. */
    public enum VoucherCouponState { AVAILABLE, REGISTERED, USED, INACTIVE }

    /** Why a granted lot exists. Both reasons produce the same non-refundable credit. */
    public enum GrantedCreditReason { VOUCHER_CREDIT, PROMOTION_REWARD }

    /**
     * The answer of the registration phase. {@code usedAt} is null until the use phase spends
     * the coupon.
     */
    public record VoucherCoupon(String code, String voucherId, VoucherCouponState state, Instant usedAt) {}

    /**
     * One granted-credit lot. {@code remainingKrw} is what is left of {@code amountKrw}, and
     * {@code expiresAt} is this lot's own expiry: granted credit runs on its own clock, so two
     * lots in the same bucket routinely expire on different days.
     */
    public record GrantedCreditLot(String id, GrantedCreditReason reason, long amountKrw,
        long remainingKrw, Instant expiresAt, boolean expired) {}

    /**
     * The granted-credit bucket, and the answer of the use phase.
     *
     * This is deliberately not the purchased wallet balance and must not be treated as one. The
     * two rules that make it different are stated as accessors rather than prose:
     * {@link #refundable()} is always false, because granted credit is never paid back out and
     * every non-usage debit is refused against it by the server; {@link #spendsFirst()} is
     * always true, because granted credit is consumed before purchased balance so it cannot
     * outlive its own expiry at the customer's expense. A bucket that reported either
     * differently is refused as a protocol failure rather than projected.
     *
     * {@code nextExpiryAt} is the earliest expiry among the lots that have not expired yet, or
     * null when there is none.
     */
    public record GrantedCredit(String workspaceId, long balanceKrw, List<GrantedCreditLot> lots,
        Instant nextExpiryAt) {
        /** Granted credit is never refundable. */
        public boolean refundable() { return false; }
        /** Granted credit is spent before purchased balance. */
        public boolean spendsFirst() { return true; }
    }

    /** Why a code was refused before any request was issued. */
    public enum VoucherCodeRefusal { REQUIRED, LENGTH, CHARSET }

    /**
     * A code this client refused locally. It names which way the code was wrong, so a typo is
     * distinguishable from a value that was never a code, and it is still a MsgmcpException, so
     * an existing catch keeps working.
     */
    public static final class VoucherCodeRefused extends MsgmcpException {
        private static final long serialVersionUID = 1L;
        private final VoucherCodeRefusal refusal;
        VoucherCodeRefused(VoucherCodeRefusal refusal) {
            super(Kind.VALIDATION);
            this.refusal = refusal;
        }
        /** Which rule the code broke. */
        public VoucherCodeRefusal refusal() { return refusal; }
    }
}
