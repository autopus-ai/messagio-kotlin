package dev.msgmcp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import static dev.msgmcp.MemberProofModels.*;

/**
 * Projections for the proof-document surface. An undeclared member is ignored; a missing required one,
 * a value outside the declared bounds, an amount whose parts do not add up, or an issue instant
 * on a state that never reached the issuer is a protocol failure rather than a repaired value.
 */
final class MemberProofResults {
    private MemberProofResults() {}
    static final String DOCUMENT_ID = "pdc_[A-Za-z0-9_-]{43}";
    static final String USAGE_MONTH = "\\d{4}-(0[1-9]|1[0-2])";
    static final int LIMIT_MAXIMUM = 100;
    // The stored bigint bound on each amount part. A correction invoice is negative, so the
    // bound is two-sided and the parts are read as signed numbers.
    private static final long CEILING = 999999999999L;
    private static final Set<String> REQUIRED = Set.of("id", "workspace_id", "kind", "type",
        "method", "state", "title", "amount", "usage_month", "created_at", "updated_at");
    private static final Set<String> OPTIONAL = Set.of("identity_mask", "usage", "content",
        "remarks", "authority_number", "charge_history_id", "corrects_document_id",
        "origin_document_id", "issued_at");

    private static String text(Map<String,Object> m, String key, int max) {
        Object value = m.get(key);
        if (value == null) return "";
        Results.protocol(value instanceof String s && s.length() <= max);
        return (String) value;
    }
    private static long part(Map<String,Object> m, String key) {
        long value = Json.signedNumber(m, key);
        Results.protocol(value >= -CEILING && value <= CEILING);
        return value;
    }
    private static String documentId(Map<String,Object> m, String key, boolean optional) {
        Object value = m.get(key);
        if (value == null && optional) return "";
        Results.protocol(value instanceof String s && s.matches(DOCUMENT_ID));
        return (String) value;
    }
    private static <E extends Enum<E>> E closed(Map<String,Object> m, String key, Class<E> type) {
        try {
            return Enum.valueOf(type, Json.string(m, key));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
    }

    /** The sum is verified, never derived: the supply/tax split belongs to the issuer. */
    static ProofAmount amount(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(Set.of("total", "supply", "tax")));
        long total = part(m, "total");
        long supply = part(m, "supply");
        long tax = part(m, "tax");
        Results.protocol(supply + tax == total);
        return new ProofAmount(total, supply, tax);
    }

    static ProofDocument document(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(REQUIRED));
        String title = text(m, "title", 256);
        Results.protocol(!title.isEmpty());
        String usageMonth = text(m, "usage_month", 7);
        Results.protocol(usageMonth.matches(USAGE_MONTH));
        ProofDocumentState state = closed(m, "state", ProofDocumentState.class);
        Object issued = m.get("issued_at");
        boolean reached = state == ProofDocumentState.ISSUED || state == ProofDocumentState.FAILED;
        Results.protocol((issued != null) == reached);
        Results.protocol(issued == null || issued instanceof String);
        return new ProofDocument(documentId(m, "id", false), identifier(m, "workspace_id"),
            closed(m, "kind", ProofDocumentKind.class),
            closed(m, "type", ProofDocumentType.class),
            closed(m, "method", ProofDocumentKind.class),
            state, title, amount(Json.object(m.get("amount"))),
            text(m, "identity_mask", 64), usageMonth, text(m, "usage", 128),
            text(m, "content", 256), text(m, "remarks", 512), text(m, "authority_number", 64),
            text(m, "charge_history_id", 128), documentId(m, "corrects_document_id", true),
            documentId(m, "origin_document_id", true),
            issued == null ? Optional.empty() : Optional.of(Results.timestamp((String) issued)),
            Results.timestamp(Json.string(m, "created_at")),
            Results.timestamp(Json.string(m, "updated_at")));
    }

    static ProofDocumentPage page(Map<String,Object> m) {
        Results.protocol(m.containsKey("documents"));
        Results.protocol(m.get("documents") instanceof List<?> rows && rows.size() <= LIMIT_MAXIMUM);
        List<ProofDocument> documents = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Object row : (List<?>) m.get("documents")) {
            ProofDocument document = document(Json.object(row));
            Results.protocol(ids.add(document.id()));
            documents.add(document);
        }
        return new ProofDocumentPage(List.copyOf(documents), documentId(m, "next_cursor", true));
    }

    /** The minted URL is bounded and declared https; nothing else is projected alongside it. */
    static ProofDocumentView view(Map<String,Object> m, ProofDocumentViewKind kind) {
        Results.protocol(m.keySet().containsAll(Set.of("url")));
        String url = Json.string(m, "url");
        Results.protocol(!url.isEmpty() && url.length() <= 2048 && url.startsWith("https://"));
        return new ProofDocumentView(kind, url);
    }

    private static String identifier(Map<String,Object> m, String key) {
        String value = Json.string(m, key);
        Results.protocol(MemberResults.identifier(value));
        return value;
    }
}
