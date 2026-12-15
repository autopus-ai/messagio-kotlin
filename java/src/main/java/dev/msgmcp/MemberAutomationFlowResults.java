package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberAutomationFlowModels.*;

/**
 * Projections for head 109. A missing member is a protocol failure; an undeclared answer member
 * is ignored. A definition is authored content and stays closed; it is checked for its outline
 * (the trigger, the start and at most twenty identified nodes of the declared kinds, within
 * 32768 bytes); each node's own members are the server's to prove at publish.
 */
final class MemberAutomationFlowResults {
    private MemberAutomationFlowResults() {}
    static final String WORKFLOW_ID = "awf_[0-9a-f]{32}";
    static final String RUN_ID = "arn_[0-9a-f]{32}";
    private static final String NODE_ID = "[a-z][a-z0-9_]{0,31}";
    private static final String REASON = "[a-z_]{1,48}";
    private static final String VISIBLE = "[!-~]{1,128}";
    private static final Set<String> KINDS = Set.of("condition", "wait", "send", "stop", "split");
    private static final Set<String> TRIGGERS = Set.of("event", "date_attribute", "segment_entry", "schedule",
        "attribute_change");
    private static final long MAXIMUM = 9007199254740991L;

    static boolean version(long value) { return value >= 1 && value <= MAXIMUM; }
    static boolean name(String value) {
        return value != null && !value.isEmpty() && value.codePointCount(0, value.length()) <= 100;
    }
    /**
     * The lenient draft the server stores: any of the three members, a trigger object, a start
     * string and node objects, within 32768 bytes, checked on the way out and on the way back.
     */
    static boolean outline(Object value) {
        if (!(value instanceof Map<?,?> m) || !Set.of("trigger", "start", "nodes").containsAll(m.keySet())) return false;
        if (m.containsKey("trigger") && !(m.get("trigger") instanceof Map<?,?>)) return false;
        if (m.containsKey("start") && !(m.get("start") instanceof String)) return false;
        if (m.containsKey("nodes") && !(m.get("nodes") instanceof List<?> nodes && nodes.stream().allMatch(Map.class::isInstance)))
            return false;
        return integral(value) && Json.write(value).getBytes(StandardCharsets.UTF_8).length <= 32768;
    }
    /** A published definition's outline: a known trigger kind and one to twenty identified nodes. */
    private static boolean published(Object value) {
        if (!outline(value) || !(value instanceof Map<?,?> m) || m.size() != 3) return false;
        if (!(m.get("trigger") instanceof Map<?,?> trigger) || !(trigger.get("kind") instanceof String kind && TRIGGERS.contains(kind))) return false;
        if (!(m.get("start") instanceof String start) || !start.matches(NODE_ID)) return false;
        List<?> nodes = (List<?>) m.get("nodes");
        if (nodes.isEmpty() || nodes.size() > 20) return false;
        for (Object one : nodes)
            if (!(one instanceof Map<?,?> node) || !(node.get("id") instanceof String id) || !id.matches(NODE_ID)
                || !(node.get("kind") instanceof String nodeKind && KINDS.contains(nodeKind))
                || !Set.of("id", "kind", "next", "condition", "wait", "send", "split").containsAll(node.keySet())) return false;
        return true;
    }
    /** Every number in the tree is integral, the only kind this client's codec reads back. */
    private static boolean integral(Object value) {
        if (value instanceof Map<?,?> m) return m.values().stream().allMatch(MemberAutomationFlowResults::integral);
        if (value instanceof List<?> l) return l.stream().allMatch(MemberAutomationFlowResults::integral);
        return !(value instanceof Number) || value instanceof Long || value instanceof Integer;
    }

    private static Map<String,Object> definition(Object value) {
        Results.protocol(outline(value));
        return Json.object(value);
    }
    private static Map<String,Object> publishedDefinition(Object value) {
        Results.protocol(published(value));
        return Json.object(value);
    }
    private static String text(Map<String,Object> m, String key, String pattern) {
        String value = Json.string(m, key);
        Results.protocol(value.matches(pattern));
        return value;
    }
    private static String optional(Map<String,Object> m, String key, String pattern) {
        Object value = m.get(key);
        Results.protocol(value == null || value instanceof String s && s.matches(pattern));
        return (String) value;
    }
    private static Long cap(Map<String,Object> m, String key, long minimum) {
        Object value = m.get(key);
        Results.protocol(value == null || value instanceof Long n && n >= minimum && n <= MAXIMUM);
        return (Long) value;
    }
    /** A lower-case wire spelling of an enum constant; any other spelling is a protocol failure. */
    private static <E extends Enum<E>> E named(Class<E> type, Object value) {
        Results.protocol(value instanceof String s && s.equals(s.toLowerCase(java.util.Locale.ROOT)));
        return MemberCrmResults.named(type, ((String) value).toUpperCase(java.util.Locale.ROOT));
    }

    static AutomationWorkflow workflow(Object value) {
        Map<String,Object> m = Json.object(value);
        List<String> fields = new ArrayList<>(List.of("id", "name", "state", "draft_definition", "row_version",
            "live_version", "daily_cost_cap_minor", "daily_send_cap", "per_subject_runs_24h", "created_at",
            "updated_at", "paused_at"));
        if (m.containsKey("stats")) fields.add("stats");
        MemberCrmResults.closed(m, fields.toArray(String[]::new));
        String name = Json.string(m, "name");
        Results.protocol(name(name));
        return new AutomationWorkflow(text(m, "id", WORKFLOW_ID), name,
            MemberCrmResults.named(WorkflowState.class, m.get("state")), definition(m.get("draft_definition")),
            MemberCrmResults.bounded(m, "row_version", 1, MAXIMUM), cap(m, "live_version", 1),
            MemberCrmResults.bounded(m, "daily_cost_cap_minor", 1, 100_000_000_000L),
            MemberCrmResults.bounded(m, "daily_send_cap", 1, 1_000_000),
            (int) MemberCrmResults.bounded(m, "per_subject_runs_24h", 1, 100),
            MemberCrmResults.at(m, "created_at"), MemberCrmResults.at(m, "updated_at"),
            MemberCrmResults.optionalAt(m.get("paused_at")),
            m.containsKey("stats") ? MemberAutomationFlowStats.stats(m.get("stats")) : null);
    }

    static AutomationWorkflowPage workflows(Map<String,Object> m) {
        Results.protocol(m.containsKey("workflows"));
        Results.protocol(m.get("workflows") instanceof List<?> rows && rows.size() <= 100);
        List<AutomationWorkflow> rows = ((List<?>) m.get("workflows")).stream().map(MemberAutomationFlowResults::workflow).toList();
        return new AutomationWorkflowPage(rows, optional(m, "next_cursor", WORKFLOW_ID));
    }

    private static AutomationPin pin(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.containsKey("advertising"));
        Results.protocol(m.get("advertising") instanceof Boolean);
        List<String> variables = new ArrayList<>();
        if (m.get("variables") != null) {
            Results.protocol(m.get("variables") instanceof List<?>);
            for (Object one : (List<?>) m.get("variables")) {
                Results.protocol(one instanceof String s && s.matches("[A-Za-z0-9_]{1,64}"));
                variables.add((String) one);
            }
        }
        Long template = m.containsKey("template_version") ? cap(m, "template_version", 1) : null;
        Results.protocol(!m.containsKey("template_version") || template != null);
        return new AutomationPin(template, (Boolean) m.get("advertising"), List.copyOf(variables));
    }

    static AutomationVersion version(Object value) {
        Map<String,Object> m = Json.object(value);
        MemberCrmResults.closed(m, "workflow_id", "version", "definition", "digest", "pins",
            "publisher_account_id", "published_at");
        Map<String,AutomationPin> pins = new LinkedHashMap<>();
        Json.object(m.get("pins")).forEach((node, pin) -> pins.put(node, pin(pin)));
        return new AutomationVersion(text(m, "workflow_id", WORKFLOW_ID), MemberCrmResults.bounded(m, "version", 1, MAXIMUM),
            publishedDefinition(m.get("definition")), text(m, "digest", "[0-9a-f]{64}"), Map.copyOf(pins),
            text(m, "publisher_account_id", VISIBLE), MemberCrmResults.at(m, "published_at"));
    }

    private static AutomationStep step(Object value) {
        Map<String,Object> m = Json.object(value);
        MemberCrmResults.closed(m, "ordinal", "node_id", "kind", "state", "outcome", "reason_code", "channel",
            "message_id", "idempotency_key", "quoted_cost_minor", "delivery", "attempts", "next_attempt_at",
            "last_error_code", "created_at", "updated_at");
        Object channel = m.get("channel");
        Object delivery = m.get("delivery");
        return new AutomationStep((int) MemberCrmResults.bounded(m, "ordinal", 1, 20), text(m, "node_id", NODE_ID),
            named(NodeKind.class, m.get("kind")), named(StepState.class, m.get("state")),
            optional(m, "outcome", "then|else|branch_[0-3]"), optional(m, "reason_code", REASON),
            channel == null ? null : MemberCrmResults.named(AutomationChannel.class, channel),
            optional(m, "message_id", VISIBLE), optional(m, "idempotency_key", "auto_[a-z2-7]{26}"),
            cap(m, "quoted_cost_minor", 0), delivery == null ? null : named(Delivery.class, delivery),
            (int) MemberCrmResults.bounded(m, "attempts", 0, 5),
            MemberCrmResults.optionalAt(m.get("next_attempt_at")), optional(m, "last_error_code", REASON),
            MemberCrmResults.at(m, "created_at"), MemberCrmResults.at(m, "updated_at"));
    }

    static AutomationRun run(Object value) {
        Map<String,Object> m = Json.object(value);
        boolean detailed = m.containsKey("steps");
        List<String> fields = new ArrayList<>(List.of("id", "workflow_id", "version", "trigger_source", "state", "reason_code",
            "cursor_node", "executed_nodes", "sends", "next_due_at", "event_id", "profile_id", "created_at",
            "updated_at", "terminal_at"));
        if (detailed) fields.add("steps");
        MemberCrmResults.closed(m, fields.toArray(String[]::new));
        List<AutomationStep> steps = null;
        if (detailed) {
            Results.protocol(m.get("steps") instanceof List<?> rows && rows.size() <= 20);
            steps = ((List<?>) m.get("steps")).stream().map(MemberAutomationFlowResults::step).toList();
        }
        Results.protocol(m.get("event_id") == null || m.get("event_id") instanceof String);
        return new AutomationRun(text(m, "id", RUN_ID), text(m, "workflow_id", WORKFLOW_ID),
            MemberCrmResults.bounded(m, "version", 1, MAXIMUM), named(TriggerSource.class, m.get("trigger_source")),
            named(RunState.class, m.get("state")),
            optional(m, "reason_code", REASON), optional(m, "cursor_node", NODE_ID),
            (int) MemberCrmResults.bounded(m, "executed_nodes", 0, 20), (int) MemberCrmResults.bounded(m, "sends", 0, 3),
            MemberCrmResults.optionalAt(m.get("next_due_at")), (String) m.get("event_id"),
            text(m, "profile_id", "prf_([0-9a-f]{32}|\\*{4}[0-9a-f]{4})"), MemberCrmResults.at(m, "created_at"),
            MemberCrmResults.at(m, "updated_at"), MemberCrmResults.optionalAt(m.get("terminal_at")), steps);
    }

    static AutomationRunPage page(Map<String,Object> m) {
        Results.protocol(m.containsKey("runs"));
        Results.protocol(m.get("runs") instanceof List<?> rows && rows.size() <= 100);
        List<AutomationRun> runs = ((List<?>) m.get("runs")).stream().map(MemberAutomationFlowResults::run).toList();
        return new AutomationRunPage(runs, optional(m, "next_cursor", RUN_ID));
    }
}
