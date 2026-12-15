package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public types for head 88's messaging experiments (MXP01..MXP04).
 *
 * THE ANALYSIS IS DESCRIPTIVE BY DECISION, AND THESE TYPES SAY SO. There is no winner, no
 * significance verdict, no confidence interval and no p-value on any record here, and there is
 * nowhere to put one: each needs a decided success metric, exposure definition, statistical
 * test and stopping rule, and none of them is decided. {@link ExperimentAnalysis} states what
 * the numbers are - a descriptive read of the message ledger's own group aggregate - and both
 * of its components are contract constants.
 *
 * COVERAGE IS STATED, NEVER ASSUMED. The unified message read begins at a migration head and is
 * not the whole past, so {@link VariantAnalysis} carries a mandatory {@link ExperimentCoverage}
 * and the number of accepted sends the ledger cannot report. It is a record component, not an
 * optional: a partial-history variant cannot be presented as complete by leaving it out.
 */
public final class MemberExperimentModels {
    private MemberExperimentModels() {}

    /** The closed lifecycle. There is no concluded state: concluding is a statistical claim. */
    public enum ExperimentState { ACTIVE, ARCHIVED }

    /** How much of a bound group's history the unified read can see. */
    public enum ExperimentCoverage { COMPLETE, PARTIAL }

    /** The closed delivery vocabulary of the message ledger. Every state is always present. */
    public record ExperimentStateCounts(long accepted, long dispatching, long providerAccepted,
        long sent, long delivered, long failed, long deliveryUnknown) {}

    /** One channel's share of a variant's numbers. */
    public record ExperimentChannelCounts(long total, ExperimentStateCounts stateCounts) {}

    /** One arm as authored: a label and an existing message group of this workspace. */
    public record ExperimentVariantInput(String label, String messageGroupId) {}

    /**
     * MXP01 request. The whole variant set is authored in one act: there is no draft and no
     * later edit, because a set that could change after numbers had been read from it would let
     * a reported figure be attributed to a group substituted afterwards.
     */
    public record ExperimentAuthorInput(String name, Instant windowFrom, Instant windowTo,
        List<ExperimentVariantInput> variants) {
        public ExperimentAuthorInput { variants = List.copyOf(variants); }
    }

    /** One bound arm. */
    public record ExperimentVariant(String variantId, String label, String messageGroupId) {}

    /** One experiment: its binding, its window and its lifecycle state. */
    public record MessagingExperiment(String experimentId, String name, ExperimentState state,
        Instant windowFrom, Instant windowTo, Instant createdAt, String createdBy,
        Instant archivedAt, List<ExperimentVariant> variants) {
        public MessagingExperiment { variants = List.copyOf(variants); }
    }

    /**
     * One variant's numbers. There is no rate, lift, interval or verdict component, and
     * {@code coverage} is mandatory: {@code unreportedAccepted} is the accepted sends of the
     * bound group the unified read cannot report, which is non-zero only for a PARTIAL variant.
     */
    public record VariantAnalysis(String variantId, String label, String messageGroupId,
        long total, ExperimentStateCounts stateCounts,
        Map<String,ExperimentChannelCounts> channels, ExperimentCoverage coverage,
        long unreportedAccepted) {
        public VariantAnalysis {
            channels = Map.copyOf(channels);
            MsgmcpException.require(coverage != null);
        }
    }

    /** What the numbers are and are not. Both components are contract constants. */
    public record ExperimentAnalysis(String kind, String source) {}

    /**
     * MXP03 answer. The experiment's own coverage is PARTIAL whenever any variant's is, so one
     * complete variant can never make an incomplete comparison read as complete.
     */
    public record ExperimentDetail(MessagingExperiment experiment, List<VariantAnalysis> variants,
        ExperimentCoverage coverage, ExperimentAnalysis analysis) {
        public ExperimentDetail { variants = List.copyOf(variants); }
    }

    /**
     * MXP05's answer: the arm one recipient belongs to. It is DERIVED, never stored - an
     * HMAC-SHA256 of the experiment identifier, the experiment's own per-experiment salt and the
     * recipient - so the same recipient always resolves to the same variant and a different
     * experiment resolves independently. {@code deterministic} is the contract's own constant
     * {@code true} and is projected rather than assumed. There is no seed, no attempt counter
     * and no random component here, because there is nothing to re-roll: retrying cannot
     * reshuffle the answer.
     */
    public record ExperimentAssignment(String experimentId, String variantId, String label,
        boolean deterministic) {
        public ExperimentAssignment { MsgmcpException.require(deterministic); }
    }
}
