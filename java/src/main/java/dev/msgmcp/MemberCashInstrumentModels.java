package dev.msgmcp;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Public types for the two member rows of the cash-instrument surface (CIN20, CIN21).
 *
 * Amounts. The contract states every amount as an integer number of won. KRW has no subunit, so
 * that integer is already the minor unit: it stays a long and is never converted, rescaled or
 * rounded anywhere in this client.
 *
 * Nothing here provisions a pool account, matches a deposit, registers a withdrawal consent or
 * cancels a charge. Those are operator routes, unreachable from a member session, and none is
 * invented.
 */
public final class MemberCashInstrumentModels {
    private MemberCashInstrumentModels() {}

    /**
     * The virtual account assigned to this workspace: the destination a member must deposit
     * into, and nothing wider. The operator pool row also carries its pool state, the workspace
     * it is assigned to and its release instant; those are proved during projection and are not
     * carried here, because a member is entitled to the number, not to the pool's bookkeeping.
     *
     * {@code toString} is the record default and prints the account number, which is the value
     * the caller asked for; it is not a credential and the server hands it out for exactly this
     * purpose. It is never logged or stored by this client.
     */
    public record MemberVirtualAccount(String id, String bankCode, String accountNumber,
        String holderName, Instant assignedAt, long version) {}

    /**
     * The certificate window. It is half-open - {@code from} inclusive, {@code to} exclusive -
     * and both bounds plus the name are the caller's own. Nothing is defaulted or widened.
     */
    public record RefundConfirmationQuery(String refundName, Instant from, Instant to) {}

    /** One refunded line. The fee is stated beside the total, never inside it. */
    public record RefundConfirmationLine(String refundId, long supplyKrw, long taxKrw,
        long feeKrw, long totalKrw) {}

    /**
     * The confirmation certificate of refunds that already completed.
     *
     * {@code issuedAt} is the Korean calendar date the server rendered the document on, not an
     * instant, so it is a {@link LocalDate}. Supply plus tax equals the total by the server's own
     * integer split; this client proves that identity and derives neither side.
     */
    public record RefundConfirmation(String refundName, LocalDate issuedAt,
        List<RefundConfirmationLine> lines, long supplyKrw, long taxKrw, long feeKrw,
        long totalKrw) {}
}
