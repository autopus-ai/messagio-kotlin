package dev.msgmcp;

/**
 * A sanitized failure. A network failure after a mutation may have an unknown outcome.
 *
 * A family may name one specific refusal as a subtype so a caller can branch on it; every such
 * subtype still reports one of the closed kinds, so an existing catch keeps working.
 *
 * Besides the kind, status and code, a refusal keeps only bounded identifiers the server stated:
 * the request id (from {@code X-Request-Id} or the envelope), the gate's reason token, which
 * envelope it arrived in and the Retry-After seconds. Never the message, the raw body or a
 * credential. A failure of a call that sent an Idempotency-Key also reports that key.
 */
public class MsgmcpException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public enum Kind { VALIDATION, HTTP, NETWORK, ABORTED, PROTOCOL }
    /** The bounded identifiers a failure may carry beside its kind, status and code. */
    record Details(String requestId, String reason, String envelope, Long retryAfter, String detail)
            implements java.io.Serializable {
        static final Details NONE = new Details(null, null, null, null, null);
    }
    private final Kind kind;
    private final int status;
    private final String code;
    private final Details details;
    private String idempotencyKey;
    private Integer attempts;
    private boolean noRetry;
    MsgmcpException(Kind kind) { this(kind, 0); }
    MsgmcpException(Kind kind, int status) { this(kind, status, null); }
    MsgmcpException(Kind kind, int status, String code) { this(kind, status, code, Details.NONE); }
    MsgmcpException(Kind kind, int status, String code, Details details) {
        super("msgmcp " + kind.name().toLowerCase() + " error", null, false, true);
        this.kind = kind;
        this.status = status;
        this.code = code;
        this.details = details == null ? Details.NONE : details;
    }
    public Kind kind() { return kind; }
    public int status() { return status; }
    /**
     * The declared refusal code the server stated, when it stated one this client recognises,
     * and null otherwise. It is a bounded token from the route's own vocabulary and never
     * upstream prose, so a caller can branch on it without carrying provider text. The flat
     * gate envelope ({@code {"error":"foreign_access_denied"}}) reports its token here too.
     */
    public String code() { return code; }
    /** The request id the server stated (X-Request-Id first, then the envelope), or null. */
    public String requestId() { return details.requestId(); }
    /**
     * The gate's bounded reason token, or null: why 추가인증 is needed on
     * {@code send_auth_required} (new_sender, expired, ip_changed, ...), or the foreign-access
     * refusal's reason.
     */
    public String reason() { return details.reason(); }
    /** The error envelope the refusal arrived in: {@code p1}, {@code p2}, {@code error_string}, or null. */
    public String envelope() { return details.envelope(); }
    /** The Retry-After seconds the server stated, or null. */
    public Long retryAfter() { return details.retryAfter(); }
    /**
     * For a protocol failure, which rule refused the answer when one is known: {@code redirect},
     * {@code response_too_large}, {@code duplicate_key}, {@code depth_exceeded},
     * {@code token_limit} or {@code decode}. Null otherwise.
     */
    public String detail() { return details.detail(); }
    /**
     * The Idempotency-Key the failed call sent (the caller's, or the UUID v4 the SDK generated
     * when an optional key was omitted), or null when it sent none. After an ambiguous failure,
     * call again with this key so the server answers the first outcome instead of sending twice.
     * The idempotency key deduplicates acceptance of a request; it does not make delivery exactly-once.
     */
    public String idempotencyKey() { return idempotencyKey; }
    MsgmcpException withIdempotencyKey(String key) {
        if (idempotencyKey == null) idempotencyKey = key;
        return this;
    }
    /** How many attempts the call started, on a failure of a generated operation; otherwise null. */
    public Integer attempts() { return attempts; }
    MsgmcpException withAttempts(int count) {
        attempts = count;
        return this;
    }
    /** A P1 guidance of retryable false, the one guidance value the client obeys. */
    boolean refusesRetry() { return noRetry; }
    MsgmcpException refusingRetry(boolean refuses) {
        noRetry = refuses;
        return this;
    }
    static void require(boolean valid) {
        if (!valid) throw new MsgmcpException(Kind.VALIDATION);
    }
    static MsgmcpException protocol() { return new MsgmcpException(Kind.PROTOCOL); }
    static MsgmcpException protocol(String detail) { return protocol(0, detail); }
    static MsgmcpException protocol(int status, String detail) {
        return new MsgmcpException(Kind.PROTOCOL, status, null, new Details(null, null, null, null, detail));
    }
}
