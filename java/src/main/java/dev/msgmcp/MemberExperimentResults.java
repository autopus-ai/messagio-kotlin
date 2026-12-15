package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberExperimentModels.*;

/**
 * Projections for head 88. A member this client does not declare is ignored, which is what keeps
 * a winner, a significance verdict, an interval or a p-value out of the answer: a server that
 * started emitting one would have it dropped here rather than forwarded.
 *
 * Two invariants are checked rather than trusted. A COMPLETE variant cannot claim accepted
 * sends it could not report, and a COMPLETE experiment cannot contain a PARTIAL variant -
 * either would present an incomplete comparison as a whole one.
 */
final class MemberExperimentResults {
    private MemberExperimentResults() {}
    private static final List<String> STATES = List.of("accepted", "dispatching",
        "provider_accepted", "sent", "delivered", "failed", "delivery_unknown");
    private static final Set<String> EXPERIMENT_REQUIRED = Set.of("experiment_id", "name",
        "state", "window_from", "window_to", "created_at", "created_by", "variants");
    private static final Set<String> EXPERIMENT_FIELDS = Set.of("experiment_id", "name", "state",
        "window_from", "window_to", "created_at", "created_by", "archived_at", "variants");
    private static final Set<String> VARIANT_FIELDS = Set.of("variant_id", "label",
        "message_group_id");
    private static final Set<String> ANALYSIS_FIELDS = Set.of("variant_id", "label",
        "message_group_id", "total", "state_counts", "channels", "coverage",
        "unreported_accepted");
    private static final Set<String> DETAIL_FIELDS = Set.of("experiment", "variants", "coverage",
        "analysis");
    private static final Set<String> ASSIGNMENT_FIELDS = Set.of("experiment_id", "variant_id",
        "label", "deterministic");

    private static ExperimentStateCounts counts(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(STATES));
        long[] read = new long[STATES.size()];
        for (int i = 0; i < STATES.size(); i++) {
            read[i] = Json.number(m, STATES.get(i));
            Results.protocol(read[i] >= 0);
        }
        return new ExperimentStateCounts(read[0], read[1], read[2], read[3], read[4], read[5],
            read[6]);
    }

    private static ExperimentChannelCounts channel(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.containsKey("total")
            && m.containsKey("state_counts"));
        long total = Json.number(m, "total");
        Results.protocol(total >= 0);
        return new ExperimentChannelCounts(total, counts(m.get("state_counts")));
    }

    private static ExperimentVariant variant(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(VARIANT_FIELDS));
        String id = Json.string(m, "variant_id"), group = Json.string(m, "message_group_id");
        String label = Json.string(m, "label");
        Results.protocol(MemberResults.identifier(id) && MemberResults.identifier(group)
            && !label.isEmpty() && label.length() <= 80);
        return new ExperimentVariant(id, label, group);
    }

    static MessagingExperiment experiment(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(EXPERIMENT_REQUIRED)
            && m.get("variants") instanceof List<?>);
        String id = Json.string(m, "experiment_id"), name = Json.string(m, "name");
        String by = Json.string(m, "created_by");
        Results.protocol(MemberResults.identifier(id) && !name.isEmpty() && name.length() <= 120
            && MemberResults.identifier(by));
        ExperimentState state;
        try { state = ExperimentState.valueOf(Json.string(m, "state")); }
        catch (IllegalArgumentException error) { throw MsgmcpException.protocol(); }
        List<?> rows = (List<?>)m.get("variants");
        Results.protocol(rows.size() >= 2 && rows.size() <= 10);
        List<ExperimentVariant> variants = new ArrayList<>();
        for (Object row : rows) variants.add(variant(row));
        Instant archived = m.get("archived_at") == null ? null
            : Results.instant(Json.string(m, "archived_at"));
        return new MessagingExperiment(id, name, state,
            Results.instant(Json.string(m, "window_from")),
            Results.instant(Json.string(m, "window_to")),
            Results.instant(Json.string(m, "created_at")), by, archived, variants);
    }

    static List<MessagingExperiment> experiments(Map<String,Object> m) {
        Results.protocol(m.get("experiments") instanceof List<?>);
        List<MessagingExperiment> rows = new ArrayList<>();
        for (Object row : (List<?>)m.get("experiments")) rows.add(experiment(Json.object(row)));
        return List.copyOf(rows);
    }

    private static VariantAnalysis analysis(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(ANALYSIS_FIELDS)
            && m.get("channels") instanceof Map<?,?>);
        String id = Json.string(m, "variant_id"), group = Json.string(m, "message_group_id");
        String label = Json.string(m, "label");
        long total = Json.number(m, "total"), unreported = Json.number(m, "unreported_accepted");
        Results.protocol(MemberResults.identifier(id) && MemberResults.identifier(group)
            && !label.isEmpty() && label.length() <= 80 && total >= 0 && unreported >= 0);
        ExperimentCoverage coverage;
        try { coverage = ExperimentCoverage.valueOf(Json.string(m, "coverage")); }
        catch (IllegalArgumentException error) { throw MsgmcpException.protocol(); }
        // A complete variant has nothing it cannot report.
        Results.protocol(coverage == ExperimentCoverage.PARTIAL || unreported == 0);
        Map<String,ExperimentChannelCounts> channels = new LinkedHashMap<>();
        ((Map<?,?>)m.get("channels")).forEach((key, row) -> {
            Results.protocol(key instanceof String);
            channels.put((String)key, channel(row));
        });
        return new VariantAnalysis(id, label, group, total, counts(m.get("state_counts")),
            channels, coverage, unreported);
    }

    static ExperimentDetail detail(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(DETAIL_FIELDS)
            && m.get("variants") instanceof List<?>);
        ExperimentCoverage coverage;
        try { coverage = ExperimentCoverage.valueOf(Json.string(m, "coverage")); }
        catch (IllegalArgumentException error) { throw MsgmcpException.protocol(); }
        Map<String,Object> stated = Json.object(m.get("analysis"));
        Results.protocol(Json.string(stated, "kind").equals("descriptive")
            && Json.string(stated, "source").equals("message_ledger_group_aggregate"));
        List<VariantAnalysis> variants = new ArrayList<>();
        for (Object row : (List<?>)m.get("variants")) variants.add(analysis(row));
        boolean anyPartial = variants.stream()
            .anyMatch(row -> row.coverage() == ExperimentCoverage.PARTIAL);
        Results.protocol(coverage == ExperimentCoverage.PARTIAL || !anyPartial);
        return new ExperimentDetail(experiment(Json.object(m.get("experiment"))), variants,
            coverage, new ExperimentAnalysis("descriptive", "message_ledger_group_aggregate"));
    }

    // The constant is projected, not assumed: a server that stopped deriving the arm - and so
    // answered deterministic false, or omitted it - is refused here rather than forwarded as an
    // answer a caller would be entitled to retry for a different variant.
    static ExperimentAssignment assignment(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(ASSIGNMENT_FIELDS)
            && Boolean.TRUE.equals(m.get("deterministic")));
        String label = Json.string(m, "label");
        Results.protocol(!label.isEmpty() && label.length() <= 80
            && MemberResults.identifier(Json.string(m, "experiment_id"))
            && MemberResults.identifier(Json.string(m, "variant_id")));
        return new ExperimentAssignment(Json.string(m, "experiment_id"),
            Json.string(m, "variant_id"), label, true);
    }
}
