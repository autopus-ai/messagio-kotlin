package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Public types for the two member settlement rows (STL04, STL05).
 *
 * Amounts. The contract states every amount as an integer number of won. KRW has no subunit, so
 * that integer is already the minor unit: it stays a long and is never converted, rescaled or
 * rounded anywhere in this client. The closing balance is checked to equal the opening balance
 * plus the period's own movements and is never derived from them.
 *
 * Nothing here closes or reopens a period, and nothing retires an expired lot. The per-period
 * read, the close and the reopen are operator routes a member session cannot reach, and the
 * retirement is a scheduled sweep, so none of them is invented here. A member therefore sees an
 * unlock as the state and the reopen count on its own statement, never as the operator's reason
 * or the balance the unlock discarded.
 */
public final class MemberSettlementModels {
    private MemberSettlementModels() {}

    /** OPEN is still accruing, CLOSED is final, REOPENED was unlocked after a close. */
    public enum SettlementState { OPEN, CLOSED, REOPENED }
    /** Who closed the period. Absent while it is still open. */
    public enum SettlementCloseActor { SCHEDULER, OPERATOR }

    /**
     * One workspace's monthly statement. The two buckets move independently: granted credit is
     * spent first and expires on its own clock, and the purchased bucket loses the refund net
     * and the retained fee separately, because the gross that left the wallet is the two
     * together.
     */
    public record SettlementPeriod(String workspaceId, int year, int month,
        SettlementState state, long openingPurchasedKrw, long openingGrantedKrw,
        long paymentsKrw, long grantsKrw, long usagePurchasedKrw, long usageGrantedKrw,
        long refundsKrw, long refundFeesKrw, long expiryPurchasedKrw, long expiryGrantedKrw,
        long closingPurchasedKrw, long closingGrantedKrw, long reopenCount, long version,
        Optional<Instant> closedAt, Optional<SettlementCloseActor> closedActor,
        Optional<String> closedBy) {}

    /** One purchased-balance lot, with the instant it dies and its one notice's state. */
    public record PurchasedExpiryLot(String id, String chargeRef, long amountKrw,
        long remainingKrw, Instant chargedAt, Instant expiresAt, boolean preExpiryNoticeSent) {}

    /**
     * When this workspace's purchased balance dies. {@code purchasedBalanceKrw} counts
     * unexpired lots only, so it is deliberately not the sum of the lots below: a lot whose
     * instant has passed but which the sweep has not retired yet is still listed and is already
     * excluded from that figure. Lots are listed soonest death first, which is the order the
     * balance will be spent in.
     */
    public record PurchasedExpirySchedule(String workspaceId, long purchasedBalanceKrw,
        int expiryYears, int noticeLeadDays, Optional<Instant> nextExpiryAt,
        List<PurchasedExpiryLot> lots) {
        public PurchasedExpirySchedule { lots = List.copyOf(lots); }
    }
}
