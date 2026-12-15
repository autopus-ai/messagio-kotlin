package dev.msgmcp;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberAutomationFlowModels.*;

/**
 * Head 109's event-triggered workflows and their run history (AFL01-AFL12). OWNER, ADMIN and
 * DEVELOPER draft; OWNER and ADMIN publish, pause, resume, archive and cancel; every member role
 * reads runs, a VIEWER masked.
 *
 * ONLY THE CREATE DECLARES AN IDEMPOTENCY KEY, and it takes the caller's own; no key is minted
 * here. Every other write names the row version the caller read, so a stale write is refused as
 * 409 {@code automation_version_conflict} rather than applied over a newer draft.
 *
 * A PUBLISH PROVES EVERY SEND NODE under the publisher's own authority and then sends to real
 * customers on every matching event. A refusal is 422 {@code automation_publish_refused} or
 * {@code automation_definition_invalid}. A cancel that loses the race to a send is 409
 * {@code already_accepted}: that message stands and the rest of the run is cancelled.
 */
public final class MemberAutomationFlowApi {
    private static final int WORKFLOW_BYTES = 33792;
    private static final int TRANSITION_BYTES = 1024;
    private final MemberRoutes routes;
    MemberAutomationFlowApi(MemberRoutes routes) { this.routes = routes; }

    private String path(String suffix) { return routes.v1("/automation" + suffix); }
    private String workflowPath(String workflowId) {
        MsgmcpException.require(workflowId != null && workflowId.matches(MemberAutomationFlowResults.WORKFLOW_ID));
        return path("/workflows/" + workflowId);
    }
    private String runPath(String runId) {
        MsgmcpException.require(runId != null && runId.matches(MemberAutomationFlowResults.RUN_ID));
        return path("/runs/" + runId);
    }
    private Map<String,Object> send(String url, String method, Map<String,Object> body, String key, int bytes, int status) {
        return routes.accept(url, method, body == null ? null : Json.write(body), key, bytes, status).body();
    }
    private static void members(Map<String,Object> body, String name, Map<String,Object> definition,
            Long cost, Long sends, Integer perSubject) {
        if (name != null) { MsgmcpException.require(MemberAutomationFlowResults.name(name)); body.put("name", name); }
        if (definition != null) { MsgmcpException.require(outline(definition)); body.put("draft_definition", definition); }
        if (cost != null) { MsgmcpException.require(cost >= 1 && cost <= 100_000_000_000L); body.put("daily_cost_cap_minor", cost); }
        if (sends != null) { MsgmcpException.require(sends >= 1 && sends <= 1_000_000); body.put("daily_send_cap", sends); }
        if (perSubject != null) {
            MsgmcpException.require(perSubject >= 1 && perSubject <= 100);
            body.put("per_subject_runs_24h", perSubject.longValue());
        }
    }
    /** A definition this codec cannot write (a fractional number, say) is a caller error. */
    private static boolean outline(Map<String,Object> definition) {
        try { return MemberAutomationFlowResults.outline(definition); } catch (MsgmcpException error) { return false; }
    }
    private Map<String,Object> transition(String workflowId, String action, long expectedRowVersion, int status) {
        MsgmcpException.require(MemberAutomationFlowResults.version(expectedRowVersion));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_row_version", expectedRowVersion);
        return send(workflowPath(workflowId) + "/" + action, "POST", body, null, TRANSITION_BYTES, status);
    }

    /**
     * AFL01, newest first with archived ones included; pass nextCursor back as the cursor. This
     * client's transport reads at most 64 KiB of answer, so a page of large drafts needs a small
     * limit.
     */
    public AutomationWorkflowPage listWorkflows(AutomationWorkflowQuery query) {
        MsgmcpException.require(query != null);
        List<String> parts = new ArrayList<>();
        if (query.cursor() != null) {
            MsgmcpException.require(query.cursor().matches(MemberAutomationFlowResults.WORKFLOW_ID));
            parts.add("cursor=" + query.cursor());
        }
        if (query.limit() != null) {
            MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
            parts.add("limit=" + query.limit());
        }
        String search = parts.isEmpty() ? "" : "?" + String.join("&", parts);
        return MemberAutomationFlowResults.workflows(routes.read(path("/workflows") + search));
    }
    /** AFL02. A draft need only decode; the graph is proved when it is published. */
    public AutomationWorkflow createWorkflow(AutomationWorkflowInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null && input.name() != null && input.draftDefinition() != null);
        Map<String,Object> body = new LinkedHashMap<>();
        members(body, input.name(), input.draftDefinition(), input.dailyCostCapMinor(), input.dailySendCap(),
            input.perSubjectRuns24h());
        return MemberAutomationFlowResults.workflow(send(path("/workflows"), "POST", body, idempotencyKey, WORKFLOW_BYTES, 201));
    }
    /** AFL03 */
    public AutomationWorkflow workflow(String workflowId) {
        AutomationWorkflow answer = MemberAutomationFlowResults.workflow(routes.read(workflowPath(workflowId)));
        Results.protocol(answer.id().equals(workflowId));
        return answer;
    }
    /** AFL04: at least one change at the row version the caller read. */
    public AutomationWorkflow updateWorkflow(String workflowId, AutomationWorkflowPatch patch) {
        String url = workflowPath(workflowId);
        MsgmcpException.require(patch != null && MemberAutomationFlowResults.version(patch.expectedRowVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_row_version", patch.expectedRowVersion());
        members(body, patch.name(), patch.draftDefinition(), patch.dailyCostCapMinor(), patch.dailySendCap(),
            patch.perSubjectRuns24h());
        MsgmcpException.require(body.size() >= 2);
        return MemberAutomationFlowResults.workflow(send(url, "PATCH", body, null, WORKFLOW_BYTES, 200));
    }
    /** AFL05 (OWNER/ADMIN): freezes the draft as the version new runs follow. */
    public AutomationVersion publishWorkflow(String workflowId, long expectedRowVersion) {
        return MemberAutomationFlowResults.version(transition(workflowId, "publish", expectedRowVersion, 201));
    }
    /** AFL06 (OWNER/ADMIN): no new run starts and running ones stop advancing. */
    public AutomationWorkflow pauseWorkflow(String workflowId, long expectedRowVersion) {
        return MemberAutomationFlowResults.workflow(transition(workflowId, "pause", expectedRowVersion, 200));
    }
    /** AFL07 (OWNER/ADMIN): a run more than a day overdue is cancelled rather than sent late. */
    public AutomationWorkflow resumeWorkflow(String workflowId, long expectedRowVersion) {
        return MemberAutomationFlowResults.workflow(transition(workflowId, "resume", expectedRowVersion, 200));
    }
    /** AFL08 (OWNER/ADMIN): final, and every run that has not ended is cancelled. */
    public AutomationWorkflow archiveWorkflow(String workflowId, long expectedRowVersion) {
        return MemberAutomationFlowResults.workflow(transition(workflowId, "archive", expectedRowVersion, 200));
    }
    /** AFL09 */
    public AutomationVersion version(String workflowId, long version) {
        MsgmcpException.require(MemberAutomationFlowResults.version(version));
        return MemberAutomationFlowResults.version(routes.read(workflowPath(workflowId) + "/versions/" + version));
    }
    /** AFL10. An omitted limit is left to the server's declared default of 50. */
    public AutomationRunPage listRuns(AutomationRunQuery query) {
        MsgmcpException.require(query != null);
        List<String> parts = new ArrayList<>();
        if (query.workflowId() != null) {
            MsgmcpException.require(query.workflowId().matches(MemberAutomationFlowResults.WORKFLOW_ID));
            parts.add("workflow_id=" + query.workflowId());
        }
        if (query.state() != null) parts.add("state=" + query.state().wire());
        if (query.cursor() != null) {
            MsgmcpException.require(query.cursor().matches(MemberAutomationFlowResults.RUN_ID));
            parts.add("cursor=" + URLEncoder.encode(query.cursor(), StandardCharsets.UTF_8));
        }
        if (query.limit() != null) {
            MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
            parts.add("limit=" + query.limit());
        }
        String search = parts.isEmpty() ? "" : "?" + String.join("&", parts);
        return MemberAutomationFlowResults.page(routes.read(path("/runs") + search));
    }
    /** AFL11: the run with its steps. */
    public AutomationRun run(String runId) {
        AutomationRun answer = MemberAutomationFlowResults.run(routes.read(runPath(runId)));
        Results.protocol(answer.id().equals(runId));
        return answer;
    }
    /** AFL12 (OWNER/ADMIN): bodyless, and nothing further is sent for the run. */
    public AutomationRun cancelRun(String runId) {
        return MemberAutomationFlowResults.run(send(runPath(runId) + "/cancel", "POST", null, null, 0, 200));
    }
}
