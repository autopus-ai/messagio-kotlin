package dev.msgmcp;

import java.time.Instant;
import java.util.Optional;

/**
 * Public types for the one member RCS acceptance row (RCS01).
 *
 * The route makes exactly one provider attempt per idempotency key. The key is the caller's:
 * this client never mints one and never reissues a request under a new key. A repeat of the same
 * key returns the stored acceptance with {@code replayed} true and makes no second attempt.
 *
 * The provider outcome is the part a caller must not misread, so the result states it three
 * ways that cannot be confused: the declared outcome, a {@code providerAccepted} flag that is
 * true only for a confirmed receipt, and a {@code providerOutcomeUnknown} flag that is true
 * only for an unknown one. An unknown outcome is neither an acceptance nor a rejection: the
 * message is stored and the money is held, so resubmitting under a fresh key could send it
 * twice, and only the message status read settles it.
 */
public final class MemberRcsSendModels {
    private MemberRcsSendModels() {}

    /** What the message was sent as. The two carry different consent rules. */
    public enum RcsClassification { TRANSACTIONAL, ADVERTISEMENT }

    /**
     * What the provider attempt produced. {@code NONE} is the empty string on the wire: a
     * stored acceptance with no attempt reported, which is what a replay of a scheduled row
     * carries.
     */
    public enum RcsProviderOutcome {
        NONE(""), ACCEPTED_RECEIPT("accepted_receipt"),
        EXPLICIT_REJECTION("explicit_rejection"), OUTCOME_UNKNOWN("outcome_unknown");
        private final String wire;
        RcsProviderOutcome(String wire) { this.wire = wire; }
        String wire() { return wire; }
        static RcsProviderOutcome of(String value) {
            for (RcsProviderOutcome outcome : values())
                if (outcome.wire.equals(value)) return outcome;
            throw MsgmcpException.protocol();
        }
    }

    /**
     * One send. A template send names both the messagebase and the product code its brand is
     * approved for; a free-text send names neither, and naming one without the other is
     * refused here rather than sent for the server to reject. {@code scheduledAt} is the
     * requested instant; omitting it sends now, and the server bounds the schedule.
     *
     * <p>{@code toString} is redacted: the body is the customer's message text.
     */
    public record RcsSendInput(String senderId, String recipient, String body, String brandId,
        RcsClassification classification, String messagebaseId, String productCode,
        Instant scheduledAt) {
        @Override public String toString() { return "RcsSendInput[redacted]"; }
    }

    /** The acceptance. The status is acceptance only; it is never delivery. */
    public record RcsSendResult(String messageId, String recipientMask,
        RcsProviderOutcome providerOutcome, boolean replayed,
        Optional<String> providerMessageId, boolean providerAccepted,
        boolean providerOutcomeUnknown) {}
}
