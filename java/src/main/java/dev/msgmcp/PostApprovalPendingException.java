package dev.msgmcp;

import java.util.Map;

/**
 * A send held for a workspace administrator's approval (전송자격인증 사후승인). The API key has no
 * IP or certificate binding, so the step-up gate kept the request instead of sending it: nothing
 * was sent, and it goes out after an OWNER or ADMIN approves it in the console. It reports kind
 * HTTP, status 202 and code {@code post_approval_pending}, so an existing catch keeps working.
 */
public final class PostApprovalPendingException extends MsgmcpException {
    private static final long serialVersionUID = 1L;
    private final String approvalId;
    private final String expiresAt;
    private final boolean replayed;

    private PostApprovalPendingException(String approvalId, String expiresAt, boolean replayed, String requestId) {
        super(Kind.HTTP, 202, "post_approval_pending", new Details(requestId, null, null, null, null));
        this.approvalId = approvalId;
        this.expiresAt = expiresAt;
        this.replayed = replayed;
    }

    /** The held send's approval id, as the console lists it. */
    public String approvalId() { return approvalId; }

    /** When the held send expires unsent, as an RFC 3339 instant. */
    public String expiresAt() { return expiresAt; }

    /** True when this answer replays a hold an earlier request with the same key created. */
    public boolean replayed() { return replayed; }

    /** Throws when a 202 answer is a hold rather than an acceptance; a malformed hold is a protocol failure. */
    static void raiseIfHeld(int status, Map<String, Object> body) { raiseIfHeld(status, body, null); }

    static void raiseIfHeld(int status, Map<?, ?> body, String requestId) {
        if (status != 202 || !"post_approval_pending".equals(body.get("status"))) return;
        if (!(body.get("approval_id") instanceof String id) || !id.matches("[!-~]{1,128}")
            || !(body.get("expires_at") instanceof String expires) || expires.length() > 64) throw protocol();
        throw new PostApprovalPendingException(id, expires, Boolean.TRUE.equals(body.get("replayed")), requestId);
    }
}
