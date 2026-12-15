package dev.msgmcp;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberExperimentModels.*;

/**
 * Head 88's member surface: authoring a messaging experiment over message groups that already
 * exist (MXP01), listing a workspace's experiments (MXP02), reading one experiment's
 * descriptive analysis (MXP03) and filing one away (MXP04).
 *
 * NOTHING HERE SENDS AND NOTHING HERE CHARGES. An experiment is a declaration about groups that
 * were already sent, so none of these four methods reaches a provider or moves money.
 *
 * THE ANALYSIS IS DESCRIPTIVE. {@link ExperimentDetail} carries no winner, no significance
 * verdict, no confidence interval and no p-value, and there is no component that could hold
 * one. Every variant states its coverage and how many accepted sends the unified read cannot
 * report, so a partial history is never presented as a whole one.
 *
 * The list answers a plain list and carries no numbers at all, by contract: aggregating every
 * variant of every experiment on a page would be an unbounded ledger read behind a cheap
 * looking answer.
 */
public final class MemberExperimentApi {
    /** The declared request bound of the authoring row. */
    private static final int AUTHOR_BYTES = 4096;
    /** The window ceiling is the message ledger's own filter bound. */
    private static final Duration WINDOW_CEILING = Duration.ofDays(31);
    /** The declared request bound of the assignment row. */
    private static final int ASSIGNMENT_BYTES = 256;
    private final MemberRoutes routes;
    MemberExperimentApi(MemberRoutes routes) { this.routes = routes; }

    private String base() { return routes.v1("/messaging-experiments"); }

    /**
     * MXP01. The whole variant set and the window are stated once and are immutable afterwards,
     * so both bounds are checked here rather than trimmed or padded.
     */
    public MessagingExperiment authorExperiment(ExperimentAuthorInput input) {
        MsgmcpException.require(input != null);
        String name = input.name();
        MsgmcpException.require(name != null && !name.isEmpty() && name.length() <= 120);
        MsgmcpException.require(input.windowFrom() != null && input.windowTo() != null);
        MsgmcpException.require(input.windowTo().isAfter(input.windowFrom())
            && !Duration.between(input.windowFrom(), input.windowTo()).minus(WINDOW_CEILING)
                .isPositive());
        List<ExperimentVariantInput> arms = input.variants();
        MsgmcpException.require(arms.size() >= 2 && arms.size() <= 10);
        List<Object> variants = new ArrayList<>();
        for (ExperimentVariantInput arm : arms) {
            MsgmcpException.require(arm != null && arm.label() != null && !arm.label().isEmpty()
                && arm.label().length() <= 80);
            MsgmcpException.require(arm.messageGroupId() != null
                && MemberResults.identifier(arm.messageGroupId()));
            Map<String,Object> one = new LinkedHashMap<>();
            one.put("label", arm.label());
            one.put("message_group_id", arm.messageGroupId());
            variants.add(one);
        }
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("window_from", Inputs.time(input.windowFrom()));
        body.put("window_to", Inputs.time(input.windowTo()));
        body.put("variants", variants);
        return MemberExperimentResults.experiment(routes.accept(base(), "POST", Json.write(body),
            null, AUTHOR_BYTES, 201).body());
    }

    /** MXP02. Bindings and windows, newest first, with no numbers. */
    public List<MessagingExperiment> listExperiments() {
        return MemberExperimentResults.experiments(routes.read(base()));
    }

    /** MXP03. The descriptive analysis, with its per-variant coverage marker. */
    public ExperimentDetail experiment(String experimentId) {
        return MemberExperimentResults.detail(
            routes.read(base() + "/" + Inputs.segment(experimentId)));
    }

    /** MXP04. Filing it away declares no outcome, and it is a bodyless POST. */
    public MessagingExperiment archiveExperiment(String experimentId) {
        String url = base() + "/" + Inputs.segment(experimentId) + "/archive";
        return MemberExperimentResults.experiment(
            routes.accept(url, "POST", null, null, AUTHOR_BYTES, 200).body());
    }

    /**
     * MXP05. The arm this recipient belongs to, DERIVED from the experiment identifier, the
     * experiment's own salt and the recipient. The same recipient always resolves to the same
     * variant and a different experiment resolves independently, so there is nothing to retry
     * for: a second call cannot reshuffle the answer. The recipient is posted rather than put in
     * a query string, because a phone number in a URL is a phone number in every access log
     * between here and the caller.
     */
    public ExperimentAssignment experimentAssignment(String experimentId, String recipient) {
        MsgmcpException.require(recipient != null && !recipient.isEmpty()
            && recipient.length() <= 128);
        String url = base() + "/" + Inputs.segment(experimentId) + "/assignment";
        return MemberExperimentResults.assignment(routes.accept(url, "POST",
            Json.write(Map.of("recipient", recipient)), null, ASSIGNMENT_BYTES, 200).body());
    }
}
