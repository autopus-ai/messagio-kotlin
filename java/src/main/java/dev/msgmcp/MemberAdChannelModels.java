package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for head 84's Kakao non-friend advertising channel (KAC01, KAC02, KAC05) and for
 * head 87's member read of the 080 unsubscribe number (BCA01).
 *
 * THE APPLICATION IS A FIVE-STATE MACHINE AND THE ADVERTISING FLAG IS DERIVED FROM APPROVAL. No
 * column stores that flag, so it is not a field here either: the application is a sealed
 * hierarchy over its state, and {@link AdChannelApplication#advertisingEnabled()} answers true
 * for exactly one permitted record. A caller cannot construct an approved view with the flag
 * off, or an unapproved view with it on, because neither is a value in this hierarchy.
 *
 * EVIDENCE RIDES THE EXISTING SENDER-EVIDENCE ROUTE. {@link AdChannelSubmission} names
 * identifiers that route already produced under the KAKAO_AD_CHANNEL purpose; there is no
 * upload here and no byte-carrying input, because the family that scans, sanitises and encrypts
 * documents already owns that path.
 *
 * NO PIN EXISTS IN THIS FILE. {@link HeldBlockCallNumber} carries the number, its state and its
 * source and nothing else: a stored PIN is a value the product holds, not a caller-facing
 * secret anyone verifies, and no route answers one.
 */
public final class MemberAdChannelModels {
    private MemberAdChannelModels() {}

    /** The five states. UNAVAILABLE is a deployment that did not select the head. */
    public enum AdChannelState { UNAVAILABLE, NOT_REQUESTED, PENDING, APPROVED, REJECTED }

    /** The one document kind this application accepts. */
    public enum AdChannelDocumentKind { KAKAO_AD_CHANNEL_APPLICATION_DOC }

    /**
     * The user decisions a deployment has not stated. A non-empty list means the submission is
     * refused rather than defaulted, so a caller reports these names instead of picking a
     * floor, a window, a document set, a retention period or an intake.
     */
    public enum AdChannelPolicyGap {
        FRIEND_COUNT_FLOOR("friend_count_floor"),
        RECENCY_DAYS("recency_days"),
        REQUIRED_DOCUMENTS("required_documents"),
        DOCUMENT_RETENTION_DAYS("document_retention_days"),
        APPROVAL_INTAKE("approval_intake");
        private final String wire;
        AdChannelPolicyGap(String wire) { this.wire = wire; }
        public String wire() { return wire; }
        static AdChannelPolicyGap of(String value) {
            for (AdChannelPolicyGap gap : values()) if (gap.wire.equals(value)) return gap;
            throw MsgmcpException.protocol();
        }
    }

    /** One attached document, named by the identifier the sender-evidence route produced. */
    public record AdChannelDocument(String evidenceId, AdChannelDocumentKind kind,
        Instant attachedAt) {}

    /** Everything an application carries apart from its state and the derived flag. */
    public record AdChannelApplicationDetail(String workspaceId, String profileId, long version,
        List<AdChannelDocument> documents, List<AdChannelPolicyGap> policyGaps,
        Long declaredFriendCount, Instant declaredLastSendAt, Instant submittedAt,
        Instant decidedAt, String decidedBy, String decisionReason) {
        public AdChannelApplicationDetail {
            documents = List.copyOf(documents);
            policyGaps = List.copyOf(policyGaps);
        }
    }

    /**
     * The application. Its state decides which record it is, and the flag is answered from the
     * record rather than stored beside it.
     */
    public sealed interface AdChannelApplication
        permits AdChannelUnavailable, AdChannelNotRequested, AdChannelPending,
            AdChannelApproved, AdChannelRejected {
        AdChannelApplicationDetail detail();
        AdChannelState state();
        /** True for the approved record only. Derived from approval and from nothing else. */
        default boolean advertisingEnabled() { return state() == AdChannelState.APPROVED; }
    }

    /** The deployment did not select this head. */
    public record AdChannelUnavailable(AdChannelApplicationDetail detail)
        implements AdChannelApplication {
        public AdChannelState state() { return AdChannelState.UNAVAILABLE; }
    }

    /** No application has been made, or a vendor refusal rolled one back to this state. */
    public record AdChannelNotRequested(AdChannelApplicationDetail detail)
        implements AdChannelApplication {
        public AdChannelState state() { return AdChannelState.NOT_REQUESTED; }
    }

    /** Recorded and committed before the vendor edge was touched. */
    public record AdChannelPending(AdChannelApplicationDetail detail)
        implements AdChannelApplication {
        public AdChannelState state() { return AdChannelState.PENDING; }
    }

    /** The one state that advertises. The vendor edge never produces this state. */
    public record AdChannelApproved(AdChannelApplicationDetail detail)
        implements AdChannelApplication {
        public AdChannelState state() { return AdChannelState.APPROVED; }
    }

    /** Refused by an operator, with the reason on the detail. */
    public record AdChannelRejected(AdChannelApplicationDetail detail)
        implements AdChannelApplication {
        public AdChannelState state() { return AdChannelState.REJECTED; }
    }

    /**
     * KAC02 request. The friend count is the member's own declaration: this product measures
     * none and does not present this value as measured.
     */
    public record AdChannelSubmission(long declaredFriendCount, Instant declaredLastSendAt,
        List<String> evidenceIds) {
        public AdChannelSubmission { evidenceIds = List.copyOf(evidenceIds); }
    }

    /** The audience an eligibility question is asked about. */
    public enum AdChannelAudience {
        FRIEND, NON_FRIEND, FRIEND_THEN_NON_FRIEND, FRIEND_GROUP_BROADCAST
    }

    /** Why a caller may not address the audience it asked about. */
    public enum AdChannelIneligibility {
        APPLICATION_NOT_APPROVED("application_not_approved"),
        UNSUBSCRIBE_NUMBER_UNRESOLVED("unsubscribe_number_unresolved"),
        AUDIENCE_NOT_GOVERNED_HERE("audience_not_governed_here");
        private final String wire;
        AdChannelIneligibility(String wire) { this.wire = wire; }
        public String wire() { return wire; }
        static AdChannelIneligibility of(String value) {
            for (AdChannelIneligibility reason : values())
                if (reason.wire.equals(value)) return reason;
            throw MsgmcpException.protocol();
        }
    }

    /**
     * The eligibility answer. An eligible answer always carries the unsubscribe number that
     * justified it - a non-friend send is required to carry one - and an ineligible answer
     * always names its reason and has no number field to read.
     */
    public sealed interface AdChannelEligibility permits AdChannelEligible, AdChannelIneligible {}

    /** Eligible, with the number that justified it. */
    public record AdChannelEligible(String unsubscribeNumber) implements AdChannelEligibility {}

    /** Not eligible, and why. */
    public record AdChannelIneligible(AdChannelIneligibility reason)
        implements AdChannelEligibility {}

    /** The two states the 080 assignment lifecycle declares. There is no third one. */
    public enum BlockCallState { ASSIGNED, RELEASED }

    /**
     * SYNTHETIC is a number drawn from the local fixture pool: evidence of our side of the
     * lifecycle only, never evidence that a carrier allocated it or that an IVR would answer.
     */
    public enum BlockCallSource { SYNTHETIC, PROVIDER }

    /** BCA01. Three components, and deliberately no fourth: no PIN and no PIN version. */
    public record HeldBlockCallNumber(String number, BlockCallState state,
        BlockCallSource source) {}
}
