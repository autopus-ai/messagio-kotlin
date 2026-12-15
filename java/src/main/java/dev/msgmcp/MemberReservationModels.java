package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public types for the member reservation families: plain reservations, split dispatch groups and
 * repeat dispatch plans. Every optional contract field is a nullable component, so an absent
 * field stays absent instead of being invented.
 */
public final class MemberReservationModels {
    private MemberReservationModels() {}

    /** One target of a direct recipient list. Variables are optional. */
    public record ReservationRecipient(String recipient, Map<String,String> variables) {}

    /** RSV01 body. Exactly one of recipients or audienceSnapshotId is supplied. */
    public record ReservationCreateInput(String senderId, String requestedType, String classification,
        String title, String body, Instant scheduledAt, List<ReservationRecipient> recipients,
        String audienceSnapshotId) {}

    /** RSV02 query. An omitted component is simply not sent. */
    public record ReservationQuery(Integer limit, String cursor, String state) {}

    /** RSV03 query over the item page of one reservation. */
    public record ReservationItemQuery(Integer itemLimit, String itemCursor) {}

    /** The reservation header shared by RSV01 through RSV06. terminalAt is null until terminal. */
    public record ReservationHeader(String reservationId, String state, long version,
        String requestedType, String classification, Instant scheduledAt, Instant dueAt,
        Instant createdAt, Instant terminalAt, String piiState, long totalCount, long pendingCount,
        long acceptedCount, long failedCount, long cancelledCount) {}

    /** The Korean wall-clock window this deployment refuses advertising in, carried verbatim. */
    public record ReservationNightWindow(String timezone, String start, String end) {}

    /** The scheduling bounds RSV02 advertises, in plain milliseconds and counts. */
    public record ReservationScheduleBounds(long minimumLeadMs, long maximumHorizonMs,
        long changeDeadlineMs, long expiryMs, long maximumSplitBatches, long splitDefaultBatchSize,
        long splitDefaultIntervalMinutes, ReservationNightWindow nightWindow) {}

    /** RSV02 page. nextCursor is null when the server sent no continuation. */
    public record ReservationPage(List<ReservationHeader> reservations, String nextCursor,
        ReservationScheduleBounds scheduleBounds) {}

    /** One reservation item. Never carries a raw recipient, only the server's mask. */
    public record ReservationItem(long ordinal, String state, String recipientMask, String messageId,
        String deliveryState, String failureCode) {}

    /** The role-safe content echo of a reservation detail. */
    public record ReservationContent(String senderId, String title, String body) {}

    /** RSV03. The header fields are projected once and carried whole. */
    public record ReservationDetail(ReservationHeader header, List<ReservationItem> items,
        String itemsNextCursor, ReservationContent content) {}

    /** SPL01 body. */
    public record ReservationSplitCreateInput(String senderId, String requestedType, String classification,
        String title, String body, List<ReservationRecipient> recipients, int batchSize,
        int intervalMinutes, Instant firstAt) {}

    /** One contiguous batch of a split group. */
    public record ReservationSplitBatch(long ordinal, Instant scheduledAt, long targetCount,
        String state, String reservationId, long version) {}

    /** SPL01/SPL03/SPL04/SPL05 response. batches and waitingBatches are optional. */
    public record ReservationSplitGroup(String groupId, String requestedType, String classification,
        long batchSize, long intervalMinutes, long totalCount, long batchCount, Instant firstAt,
        String state, long version, Long waitingBatches, List<ReservationSplitBatch> batches) {}

    /** SPL02 page. */
    public record ReservationSplitGroupPage(List<ReservationSplitGroup> groups, String nextCursor) {}

    /** RPT01 body. denyNight is optional and only sent when supplied. */
    public record ReservationRepeatCreateInput(String originReservationId, String unit, int interval,
        int count, Boolean denyNight, Instant firstAt) {}

    /** One round of a repeat plan. */
    public record ReservationRepeatRound(long ordinal, Instant scheduledAt, String state,
        String reservationId, long version) {}

    /** RPT01/RPT03/RPT04/RPT05 response. rounds and waitingRounds are optional. */
    public record ReservationRepeatPlan(String planId, String originReservationId, String unit,
        long interval, long count, boolean denyNight, Instant firstAt, String state, long version,
        Long waitingRounds, List<ReservationRepeatRound> rounds) {}

    /** RPT02 page. */
    public record ReservationRepeatPlanPage(List<ReservationRepeatPlan> plans, String nextCursor) {}

    /**
     * DSH01: the scheduling summary of one Korean day. The waiting counts of the two additive
     * capabilities are present only when the capability is selected, so both are optional.
     */
    public record ReservationDashboard(Instant day, java.util.Map<String,Long> stateCounts,
        long scheduledToday, long pendingToday, Long waitingRepeatRounds, Long waitingSplitBatches) {
        public ReservationDashboard { stateCounts = java.util.Map.copyOf(stateCounts); }
    }
}
