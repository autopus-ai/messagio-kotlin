package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberProofModels.*;

/**
 * The member half of the proof-document surface: the three reads and the one write a member owns
 * (PRD01, PRD02, PRD03, PRD04).
 *
 * Members never request issuance, so nothing here issues, cancels, corrects or transmits a
 * document; those are operator routes and none is reachable from a member session. The reissue
 * route declares no request body and no idempotency key, so neither is sent and neither is
 * minted, and an uncertain outcome is raised to the caller, who reads the document back.
 */
public final class MemberProofApi {
    private final MemberRoutes routes;
    MemberProofApi(MemberRoutes routes) { this.routes = routes; }

    /** PRD01. An omitted filter is left out of the request; no default is restated here. */
    public ProofDocumentPage listProofDocuments(ProofDocumentQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) {
            if (query.kind() != null) values.put("kind", query.kind().name());
            if (query.type() != null) values.put("type", query.type().name());
            if (query.state() != null) values.put("state", query.state().name());
            if (query.usageMonth() != null) {
                MsgmcpException.require(query.usageMonth().matches(MemberProofResults.USAGE_MONTH));
                values.put("usage_month", query.usageMonth());
            }
            if (query.cursor() != null) {
                MsgmcpException.require(query.cursor().matches(MemberProofResults.DOCUMENT_ID));
                values.put("cursor", query.cursor());
            }
            if (query.limit() != null) {
                MsgmcpException.require(query.limit() >= 1
                    && query.limit() <= MemberProofResults.LIMIT_MAXIMUM);
                values.put("limit", String.valueOf(query.limit()));
            }
        }
        return MemberProofResults.page(routes.read(documents() + Inputs.query(values)));
    }

    /** PRD02. */
    public ProofDocument proofDocument(String documentId) {
        return MemberProofResults.document(routes.read(item(documentId)));
    }

    /**
     * PRD03. Nothing is stored server-side, so every call mints a fresh issuer URL. The answer is
     * short-lived credential material: it is handed to the caller and is not retained, cached or
     * printed here, and its own type redacts the URL when it is written out.
     */
    public ProofDocumentView proofDocumentView(String documentId, ProofDocumentViewKind kind) {
        MsgmcpException.require(kind != null);
        Map<String,String> values = new LinkedHashMap<>();
        values.put("type", kind.name());
        return MemberProofResults.view(routes.read(item(documentId) + "/view" + Inputs.query(values)), kind);
    }

    /**
     * PRD04: reissue a failed cash receipt, keeping the same document id. The server re-reads the
     * workspace's current proof preference and refuses when it no longer selects cash receipts;
     * the caller states the preference it is acting on, so that refusal arrives as its own
     * {@link ProofPreferenceRefused} rather than an undifferentiated conflict.
     */
    public ProofDocument reissueProofDocument(String documentId, ProofMethod currentMethod) {
        String url = item(documentId) + "/reissue";
        MsgmcpException.require(currentMethod != null);
        if (currentMethod != ProofMethod.CASH_RECEIPT) throw new ProofPreferenceRefused(currentMethod);
        return MemberProofResults.document(routes.accept(url, "POST", null, null, 0, 200).body());
    }

    private String item(String documentId) {
        MsgmcpException.require(documentId != null
            && documentId.matches(MemberProofResults.DOCUMENT_ID));
        return documents() + "/" + documentId;
    }

    private String documents() { return routes.v1("/proof-documents"); }
}
