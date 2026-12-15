package dev.msgmcp;

import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberAutomationFlowModels.*;

/** The closed projection of a workflow's stats for the current Korean day (AFL03 only). */
final class MemberAutomationFlowStats {
    private MemberAutomationFlowStats() {}
    private static final long MAXIMUM = 9007199254740991L;
    private static final Set<String> TRIGGER_ERRORS = Set.of("segment_unavailable", "audience_too_large",
        "occurrence_missed", "evaluation_failed");

    static WorkflowStats stats(Object value) {
        Map<String,Object> m = Json.object(value);
        boolean scheduled = m.containsKey("trigger");
        if (scheduled) MemberCrmResults.closed(m, "kst_day", "sends_today", "spent_minor_today", "runs_refused_today",
            "split_branches", "trigger");
        else MemberCrmResults.closed(m, "kst_day", "sends_today", "spent_minor_today", "runs_refused_today",
            "split_branches");
        String day = Json.string(m, "kst_day");
        Results.protocol(day.matches("\\d{4}-\\d{2}-\\d{2}"));
        Results.protocol(m.get("split_branches") instanceof List<?>);
        List<SplitBranchCount> branches = ((List<?>) m.get("split_branches")).stream().map(MemberAutomationFlowStats::branch).toList();
        return new WorkflowStats(day, MemberCrmResults.bounded(m, "sends_today", 0, MAXIMUM),
            MemberCrmResults.bounded(m, "spent_minor_today", 0, MAXIMUM),
            MemberCrmResults.bounded(m, "runs_refused_today", 0, MAXIMUM), branches,
            scheduled ? trigger(m.get("trigger")) : null);
    }

    private static SplitBranchCount branch(Object value) {
        Map<String,Object> m = Json.object(value);
        MemberCrmResults.closed(m, "version", "node_id", "branch", "runs");
        String node = Json.string(m, "node_id");
        Results.protocol(node.matches("[a-z][a-z0-9_]{0,31}"));
        return new SplitBranchCount(MemberCrmResults.bounded(m, "version", 1, MAXIMUM), node,
            (int) MemberCrmResults.bounded(m, "branch", 0, 3), MemberCrmResults.bounded(m, "runs", 0, MAXIMUM));
    }

    private static TriggerSummary trigger(Object value) {
        Map<String,Object> m = Json.object(value);
        MemberCrmResults.closed(m, "next_due_at", "last_evaluated_at", "last_error_code", "evaluations");
        Object code = m.get("last_error_code");
        Results.protocol(code == null || TRIGGER_ERRORS.contains(code));
        return new TriggerSummary(MemberCrmResults.at(m, "next_due_at"), MemberCrmResults.optionalAt(m.get("last_evaluated_at")),
            (String) code, MemberCrmResults.bounded(m, "evaluations", 0, MAXIMUM));
    }
}
