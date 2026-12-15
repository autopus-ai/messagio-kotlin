package dev.msgmcp;

import java.util.UUID;

/**
 * The Idempotency-Key a generated operation sends. A required key is the caller's (1-128 visible
 * ASCII) and its absence is refused before sending. An optional key (the customer email writes,
 * 1-256 visible ASCII, as Resend) is sent verbatim when supplied; when omitted one random UUID v4
 * is generated for the call. Every attempt of a retried call repeats the key.
 */
final class IdempotencyKeys {
    private IdempotencyKeys() {}

    /** The key to send for {@code mode} ({@code required}, {@code optional} or {@code none}), or null. */
    static String resolve(String mode, String supplied) {
        return switch (mode == null ? "none" : mode) {
            case "required" -> ApiRequests.visible(supplied, 128);
            case "optional" -> supplied == null ? generate() : ApiRequests.visible(supplied, 256);
            case "none" -> null;
            default -> throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
        };
    }

    /** A fresh lowercase UUID v4 from the platform's cryptographically strong generator. */
    static String generate() { return UUID.randomUUID().toString(); }
}
