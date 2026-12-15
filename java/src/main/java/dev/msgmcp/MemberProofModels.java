package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Public types for the member half of the proof-document surface (PRD01..PRD04): tax invoices
 * and cash receipts.
 *
 * Two rules live in the types rather than in prose. An amount is three whole-KRW longs and the
 * projection verifies total = supply + tax instead of deriving either side, so a drifting server
 * is a protocol failure and never a quietly corrected number. A view answer is credential
 * material: it is its own type whose toString redacts the URL, so the material only leaves
 * through the named accessor.
 */
public final class MemberProofModels {
    private MemberProofModels() {}

    /** One stored state. ISSUED means the tax-authority transmission succeeded. */
    public enum ProofDocumentState { PENDING, ISSUED, FAILED, CANCELED }

    public enum ProofDocumentKind { TAX_INVOICE, CASH_RECEIPT }

    public enum ProofDocumentType {
        CHARGE, USAGE, BILLING, MINUS, SAVEPLAN, REFUND_FEE, INCOME_DEDUCTION, EXPENSE_PROOF
    }

    /** The rendering asked of the issuer. Nothing is stored, so each one is a fresh fetch. */
    public enum ProofDocumentViewKind { VIEW, PRINT, PDF }

    /** The workspace proof preference a reissue is acting on. */
    public enum ProofMethod { NONE, TAX_INVOICE, CASH_RECEIPT }

    /** Three integer parts. The sum is checked on projection, never recomputed from a part. */
    public record ProofAmount(long total, long supply, long tax) {}

    /**
     * A projected document. The identity is already masked; there is no unmasked variant of that
     * field anywhere in this client. An absent optional field is the empty string, and an issue
     * instant exists only for a document that reached the issuer.
     */
    public record ProofDocument(String id, String workspaceId, ProofDocumentKind kind,
        ProofDocumentType type, ProofDocumentKind method, ProofDocumentState state, String title,
        ProofAmount amount, String identityMask, String usageMonth, String usage, String content,
        String remarks, String authorityNumber, String chargeHistoryId, String correctsDocumentId,
        String originDocumentId, Optional<Instant> issuedAt, Instant createdAt, Instant updatedAt) {

        /** A member may reissue only a failed cash receipt. */
        public boolean reissuable() {
            return kind == ProofDocumentKind.CASH_RECEIPT && state == ProofDocumentState.FAILED;
        }
    }

    /** PRD01 response. The cursor is empty when the page is the last one. */
    public record ProofDocumentPage(List<ProofDocument> documents, String nextCursor) {}

    /** PRD01 filter. An absent value is left out of the request; no default is restated. */
    public record ProofDocumentQuery(ProofDocumentKind kind, ProofDocumentType type,
        ProofDocumentState state, String usageMonth, String cursor, Integer limit) {}

    /**
     * PRD03 answer: short-lived issuer credential material. toString redacts the URL so a log
     * line or a collection dump keeps nothing usable; a caller that needs the material reaches
     * for url() and does not store it.
     */
    public record ProofDocumentView(ProofDocumentViewKind kind, String url) {
        @Override
        public String toString() {
            return "ProofDocumentView[kind=" + kind + ", url=[redacted]]";
        }
    }

    /**
     * The reissue refusal that is not a generic validation failure: the workspace proof
     * preference no longer selects cash receipts, so the server would refuse too. It is its own
     * type rather than a shared conflict, and it is still a MsgmcpException, so an existing
     * catch keeps working.
     */
    public static final class ProofPreferenceRefused extends MsgmcpException {
        private static final long serialVersionUID = 1L;
        private final ProofMethod method;
        ProofPreferenceRefused(ProofMethod method) {
            super(Kind.VALIDATION);
            this.method = method;
        }
        /** The preference the caller stated. */
        public ProofMethod method() { return method; }
    }
}
