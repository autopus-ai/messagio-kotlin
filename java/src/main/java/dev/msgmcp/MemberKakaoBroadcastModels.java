package dev.msgmcp;

/**
 * Public types for the Kakao brand-message broadcast lifecycle, its estimate and the Kakao
 * send-group claim and cancellation (KBF01-KBF08).
 *
 * A broadcast is schedule-only. {@link BroadcastRequest} has no immediate member and no
 * constructor accepts one, so an immediate broadcast cannot be expressed here at all.
 *
 * The provider's status is authoritative: pause, resume and terminate answer with the state the
 * vendor reported rather than an assumed transition.
 *
 * A reconciliation has four outcomes and only two of them are success. {@link Reconciliation}
 * carries {@code settled}, so a refund that could not be posted and a termination that refunded
 * the pre-charge cannot be read as a settled send.
 *
 * An absent optional member is null.
 */
public final class MemberKakaoBroadcastModels {
    private MemberKakaoBroadcastModels() {}

    /** The six broadcast states. The vendor owns which one is current. */
    public enum BroadcastStatus { READY, SENDING, PAUSED, DONE, TERMINATED, BLOCKED }

    /** The shared send-group state a broadcast and an ordinary group both project onto. */
    public enum SendGroupState { RESERVED, PROCESSING, SENDING, DONE, FAILED, CANCELLED }

    /** The audience a Kakao send group addresses. */
    public enum SendGroupAudience { FRIEND, NON_FRIEND, FRIEND_THEN_NON_FRIEND,
        FRIEND_GROUP_BROADCAST }

    /** Which kind of reservation the group belongs to. */
    public enum SendGroupKind { NORMAL, BROADCAST, EXPERIMENT }

    /** The bubble format of the broadcast template. */
    public enum BubbleFormat { TEXT, IMAGE, WIDE, WIDE_ITEM_LIST, CAROUSEL_FEED }

    /** The four reconciliation outcomes of the pre-charge. */
    public enum ReconciliationOutcome { SETTLED, REFUNDED, REFUND_PENDING,
        TERMINATED_WITH_REFUND }

    /**
     * The broadcast to schedule. The start instant is the vendor's fourteen digits and the total
     * is the positive population the pre-charge is computed from; both are validated before the
     * request is issued. There is no immediate member: this send is schedule-only.
     */
    public record BroadcastRequest(String profileId, String templateId, BubbleFormat bubbleFormat,
        String startInstant, long total) {}

    /** The estimate query. The same two validations apply as to a request. */
    public record BroadcastEstimateQuery(String profileId, String startInstant, long total) {}

    /** The vendor's answer: how many it expects to reach and how long it expects to take. */
    public record BroadcastEstimate(long expectedCount, long estimatedDurationSeconds) {}

    /**
     * One stored broadcast. {@code total} is derived exactly as the server derives it: the
     * largest of expected, sent and current, because they are three observations of one
     * population and nothing sums them. An absent count reads as zero in that derivation and
     * stays null on the field itself.
     */
    public record Broadcast(String id, String workspaceId, String groupId, String templateId,
        String vendorBroadcastId, BroadcastStatus status, String startInstant, Long expectedCount,
        Long sentCount, Long currentCount, String priceCode, Long chargedMinor, String updatedAt,
        long total) {}

    /**
     * The reconciliation of the pre-charge. {@code settled} is true only when the money is
     * final: nothing was owed, or the overcharge was actually returned. A refund the ledger
     * could not post stays unsettled, and a terminated broadcast is a cancelled send however
     * much of it was refunded.
     */
    public record Reconciliation(ReconciliationOutcome outcome, boolean settled,
        long refundedMinor, boolean refundPending) {}

    /** What a broadcast request answers. */
    public record BroadcastOutcome(Broadcast broadcast, Reconciliation reconciliation,
        boolean cloned) {}

    /**
     * The reader's view of a broadcast. The group id carries the BROADCAST- prefix so a reader
     * holding one id can tell a broadcast group from an ordinary send group.
     */
    public record BroadcastProjection(String groupId, SendGroupState status, long total) {}

    /** One Kakao send group, as the dispatch-now claim and the cancellation answer it. */
    public record SendGroup(String id, String workspaceId, String memberId,
        SendGroupAudience audience, SendGroupKind reservationKind, SendGroupState state,
        String broadcastId, Long fallbackFailureCount, String fallbackGroupId) {}
}
