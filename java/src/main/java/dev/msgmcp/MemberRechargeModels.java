package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for the member auto-recharge surface (ARC01, ARC02, ARC03). Every KRW amount the
 * contract declares as an integer stays a long and is never converted, rescaled or rounded.
 *
 * The adopted rules carry no quiet window and no daily or monthly cap, so no such field exists
 * here. An attempt is a sealed hierarchy rather than one record with a state string, so the
 * terminal credit failure cannot be handled by the branch written for a retryable attempt.
 */
public final class MemberRechargeModels {
    private MemberRechargeModels() {}

    /** The status a stored setting reports. Only the runtime produces SUSPENDED. */
    public enum AutoRechargeStatus { ON, OFF, SUSPENDED }

    /** The status a member may write. */
    public enum AutoRechargeRequestedStatus { ON, OFF }

    /** The closed suspension vocabulary. NONE is the empty reason of an unsuspended setting. */
    public enum AutoRechargeSuspendReason { NONE, RETRY_EXHAUSTED, DOCUMENT_EXPIRED, MEMBER_INACTIVE }

    /** ARC01/ARC02 response. A suspension always states its reason and nothing else carries one. */
    public record AutoRechargeSetting(AutoRechargeStatus status, AutoRechargeSuspendReason suspendReason,
        long minimumBalanceKrw, long chargeAmountKrw, boolean charging, long version) {}

    /** ARC02 request: the caller states every value and the version it expects to replace. */
    public record AutoRechargeInput(AutoRechargeRequestedStatus status, long minimumBalanceKrw,
        long chargeAmountKrw, long expectedVersion) {}

    /** The fields every attempt carries, whatever its state. */
    public record AutoRechargeAttemptDetail(String id, String retryGroup, int attemptCount, String orderId,
        String paymentMethodId, long chargeAmountKrw, String providerResultCode,
        String providerResultMessage, String providerTradeId, Instant createdAt) {}

    /** ARC03 row. */
    public sealed interface AutoRechargeAttempt
        permits AutoRechargeAttemptOpen, AutoRechargeAttemptRetrying, AutoRechargeAttemptExhausted,
            AutoRechargeAttemptSucceeded, AutoRechargeAttemptCreditFailed {
        AutoRechargeAttemptDetail detail();
    }

    /** The debit is in flight. */
    public record AutoRechargeAttemptOpen(AutoRechargeAttemptDetail detail) implements AutoRechargeAttempt {}

    /** The debit was refused and the runtime scheduled the next one at the stated instant. */
    public record AutoRechargeAttemptRetrying(AutoRechargeAttemptDetail detail, Instant nextAttemptAt)
        implements AutoRechargeAttempt {}

    /** The debit was refused and no further attempt is scheduled for this cycle. */
    public record AutoRechargeAttemptExhausted(AutoRechargeAttemptDetail detail) implements AutoRechargeAttempt {}

    /** The debit was taken and the balance was credited. */
    public record AutoRechargeAttemptSucceeded(AutoRechargeAttemptDetail detail) implements AutoRechargeAttempt {}

    /**
     * The debit was taken and the credit failed. Terminal for retry: this awaits manual
     * reconciliation and must never be re-debited.
     */
    public record AutoRechargeAttemptCreditFailed(AutoRechargeAttemptDetail detail) implements AutoRechargeAttempt {}

    /** ARC03 response. */
    public record AutoRechargeAttemptPage(List<AutoRechargeAttempt> attempts) {}
}
