package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public types for head 109's automation flows (AFL01-AFL12).
 *
 * A DEFINITION IS THE SERVER'S OWN GRAPH and travels as the decoded JSON object, because a
 * draft need only decode: the trigger kinds, the nodes and the graph rules are proved when it is
 * published. This client's JSON codec refuses non-integral numbers, so a definition whose
 * condition compares against a fractional number cannot be written or read here; use the
 * TypeScript client or the console for those.
 *
 * AN ACCEPTED STEP WAS ACCEPTED FOR DELIVERY, NEVER DELIVERED. {@link StepState#ACCEPTED} is the
 * platform's acceptance of the send, exactly as a member send reports it; an RCS step's provider
 * attempt is its {@link Delivery}.
 */
public final class MemberAutomationFlowModels {
    private MemberAutomationFlowModels() {}

    public enum WorkflowState { DRAFT, ACTIVE, PAUSED, ARCHIVED }

    /** A run's state, with the contract's lower-case spelling on the wire. */
    public enum RunState {
        RECEIVED, WAITING, RUNNING, COMPLETED, FAILED, UNKNOWN, CANCELLED;
        public String wire() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** A step's state; ACCEPTED means accepted for delivery, never delivered. */
    public enum StepState {
        RUNNING, COMPLETED, ACCEPTED, FAILED, UNKNOWN, CANCELLED;
        public String wire() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum NodeKind {
        CONDITION, WAIT, SEND, STOP, SPLIT;
        public String wire() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** What started a run: an event's source, or the trigger kind that runs on its own. */
    public enum TriggerSource {
        SERVER, COMMERCE, BROWSER, IOS, ANDROID, DATE_ATTRIBUTE, SEGMENT_ENTRY, SCHEDULE, ATTRIBUTE_CHANGE;
        public String wire() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /**
     * An RCS step's provider attempt, made after the acceptance committed: PENDING until it
     * settles; SENT (charge captured), REFUSED (hold released), UNKNOWN (hold left to recovery)
     * or EXPIRED (not attempted in time, hold released).
     */
    public enum Delivery { PENDING, SENT, REFUSED, UNKNOWN, EXPIRED }

    public enum AutomationChannel { ALIMTALK, BRAND, RCS, SMS }

    /** Runs counted on one split branch of one published version. */
    public record SplitBranchCount(long version, String nodeId, int branch, long runs) {}

    /** A scheduled trigger's evaluations; lastErrorCode is null when the last one succeeded. */
    public record TriggerSummary(Instant nextDueAt, Instant lastEvaluatedAt, String lastErrorCode, long evaluations) {}

    /**
     * Today's figures on the Korean calendar. spentMinorToday is KRW minor units (100 = 1 KRW);
     * trigger is null unless the trigger is scheduled.
     */
    public record WorkflowStats(String kstDay, long sendsToday, long spentMinorToday, long runsRefusedToday,
        List<SplitBranchCount> splitBranches, TriggerSummary trigger) {}

    /**
     * A workflow and its draft. Both caps are always set: the cost cap in KRW minor units (100 =
     * 1 KRW). stats is answered by the single-workflow read only and is null otherwise.
     */
    public record AutomationWorkflow(String id, String name, WorkflowState state,
        Map<String,Object> draftDefinition, long rowVersion, Long liveVersion,
        long dailyCostCapMinor, long dailySendCap, int perSubjectRuns24h,
        Instant createdAt, Instant updatedAt, Instant pausedAt, WorkflowStats stats) {}

    public record AutomationWorkflowPage(List<AutomationWorkflow> workflows, String nextCursor) {}

    /** Workflow list paging; a null member is left to the server's declared default. */
    public record AutomationWorkflowQuery(String cursor, Integer limit) {
        public static AutomationWorkflowQuery first() { return new AutomationWorkflowQuery(null, null); }
    }

    /**
     * A new workflow. A null cap or run limit takes the server's default (5,000,000 minor =
     * 50,000 KRW and 1,000 sends).
     */
    public record AutomationWorkflowInput(String name, Map<String,Object> draftDefinition,
        Long dailyCostCapMinor, Long dailySendCap, Integer perSubjectRuns24h) {}

    /**
     * A draft change at the row version the caller read. A null member is unchanged; a cap can be
     * raised or lowered but never removed. The live version changes only by publishing.
     */
    public record AutomationWorkflowPatch(long expectedRowVersion, String name,
        Map<String,Object> draftDefinition, Long dailyCostCapMinor, Long dailySendCap,
        Integer perSubjectRuns24h) {}

    /** What publishing proved about one send node. */
    public record AutomationPin(Long templateVersion, boolean advertising, List<String> variables) {}

    /** One published, immutable version; runs keep the version they started on. */
    public record AutomationVersion(String workflowId, long version, Map<String,Object> definition,
        String digest, Map<String,AutomationPin> pins, String publisherAccountId, Instant publishedAt) {}

    /**
     * One executed node. outcome is then or else for a condition and branch_0 to branch_3 for a
     * split. A VIEWER reads messageId and idempotencyKey as null.
     */
    public record AutomationStep(int ordinal, String nodeId, NodeKind kind, StepState state,
        String outcome, String reasonCode, AutomationChannel channel, String messageId,
        String idempotencyKey, Long quotedCostMinor, Delivery delivery, int attempts, Instant nextAttemptAt,
        String lastErrorCode, Instant createdAt, Instant updatedAt) {}

    /**
     * One run. A VIEWER reads eventId as null and a masked profileId; steps are present on the
     * single-run read only.
     */
    public record AutomationRun(String id, String workflowId, long version, TriggerSource triggerSource,
        RunState state, String reasonCode, String cursorNode, int executedNodes, int sends, Instant nextDueAt,
        String eventId, String profileId, Instant createdAt, Instant updatedAt, Instant terminalAt,
        List<AutomationStep> steps) {}

    public record AutomationRunPage(List<AutomationRun> runs, String nextCursor) {}

    /** Run history filters; every null member is left to the server's declared default. */
    public record AutomationRunQuery(String workflowId, RunState state, String cursor, Integer limit) {
        public static AutomationRunQuery all() { return new AutomationRunQuery(null, null, null, null); }
    }
}
