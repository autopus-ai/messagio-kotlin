package dev.msgmcp;

import java.util.Map;

/**
 * Reads a refusal body into the one typed failure. Three envelopes exist: P1 flat
 * {@code {code,message}} (optionally with field, reason, index, request_id and the email guidance), P2 nested {@code {error:{code,message,request_id,...}}} and the flat
 * gate string {@code {error:"foreign_access_denied",reason}}. Only bounded tokens survive: the
 * code, the request id, the gate's reason and the Retry-After seconds; never the message.
 */
final class ErrorBodies {
    private ErrorBodies() {}

    static MsgmcpException failure(int status, Object body, String requestIdHeader, String retryAfterHeader) {
        String code = null, envelope = null, reason = null, bodyRequestId = null;
        boolean refusesRetry = false;
        if (body instanceof Map<?, ?> map) {
            Object error = map.get("error");
            if (error instanceof Map<?, ?> inner) {
                envelope = "p2";
                code = token(inner.get("code"));
                bodyRequestId = id(inner.get("request_id"));
                reason = reason(inner.get("reason"));
            } else if (error instanceof String text) {
                envelope = "error_string";
                code = token(text);
                reason = reason(map.get("reason"));
            } else if (flat(map)) {
                envelope = "p1";
                code = token(map.get("code"));
                bodyRequestId = id(map.get("request_id"));
                refusesRetry = Boolean.FALSE.equals(map.get("retryable"));
            }
        }
        String requestId = id(requestIdHeader);
        return new MsgmcpException(MsgmcpException.Kind.HTTP, status, code, new MsgmcpException.Details(
            requestId != null ? requestId : bodyRequestId, reason, envelope, retryAfter(retryAfterHeader), null)).refusingRetry(refusesRetry);
    }

    private static final java.util.Set<String> FLAT_MEMBERS = java.util.Set.of("code", "message", "field", "reason", "index", "request_id",
        "impact", "next_action", "actor", "retryable", "retry_after_seconds");

    /**
     * The flat P1 envelope: a string code, a non-empty string message and only the optional
     * members field, reason and request_id (strings) and index (an integer of at least 0), plus
     * the email guidance: impact, next_action and actor (strings), retryable (a
     * boolean) and retry_after_seconds (an integer of at least 0); their values are not kept. Any
     * other member or a mistyped one means the body is not P1, so it yields no code or envelope.
     */
    private static boolean flat(Map<?, ?> map) {
        if (!(map.get("code") instanceof String) || !(map.get("message") instanceof String message) || message.isEmpty()) return false;
        for (Map.Entry<?, ?> member : map.entrySet()) {
            if (!(member.getKey() instanceof String name) || !FLAT_MEMBERS.contains(name)) return false;
            Object value = member.getValue();
            boolean typed = switch (name) {
                case "index", "retry_after_seconds" -> value instanceof Long count && count >= 0;
                case "retryable" -> value instanceof Boolean;
                default -> value instanceof String;
            };
            if (!typed) return false;
        }
        return true;
    }

    /** A declared refusal code: a bounded lower-case token, so upstream prose never surfaces. */
    static String token(Object value) {
        return value instanceof String text && text.matches("[a-z][a-z0-9_]{2,63}") ? text : null;
    }

    private static String id(Object value) {
        return value instanceof String text && text.matches("[!-~]{1,128}") ? text : null;
    }

    private static String reason(Object value) {
        return value instanceof String text && text.matches("[a-z_]{1,32}") ? text : null;
    }

    private static Long retryAfter(String header) {
        return header != null && header.matches("[0-9]{1,9}") ? Long.valueOf(header) : null;
    }
}
