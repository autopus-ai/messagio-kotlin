package dev.msgmcp.kotlin

import java.time.Duration
import java.time.Instant
import dev.msgmcp.IdentityTokens as JavaIdentityTokens
import dev.msgmcp.WebhookSignature as JavaWebhookSignature

/**
 * Receiver-side webhook verification (head 106), delegated to the Java SDK. Anything that came
 * with the request answers false (missing or malformed headers, a stale timestamp, a mismatch);
 * only the caller's misuse (a malformed `whsec_` secret, a negative tolerance) raises
 * [MsgmcpError.Validation]. Verify the raw received bytes, never re-serialised JSON.
 */
public object WebhookSignature {
    /** The window senders and receivers agree on when none is stated. */
    public val DEFAULT_TOLERANCE: Duration = JavaWebhookSignature.DEFAULT_TOLERANCE

    public fun verify(
        payload: ByteArray,
        signatureHeader: String?,
        timestampHeader: String?,
        secret: String,
        tolerance: Duration = DEFAULT_TOLERANCE,
        now: Instant = Instant.now(),
    ): Boolean = mapped {
        JavaWebhookSignature.verify(payload, signatureHeader, timestampHeader, secret, tolerance, now)
    }

    /** The body as received text, signed as its UTF-8 bytes. */
    public fun verify(
        payload: String,
        signatureHeader: String?,
        timestampHeader: String?,
        secret: String,
        tolerance: Duration = DEFAULT_TOLERANCE,
        now: Instant = Instant.now(),
    ): Boolean = verify(payload.toByteArray(Charsets.UTF_8), signatureHeader, timestampHeader, secret, tolerance, now)
}

/**
 * Signs the canonical HS256 identity token a device presents with a publishable ingest key,
 * byte-identical to every other SDK (shared contracts/v1/crm-vectors).
 */
public object IdentityTokens {
    /** The longest lifetime the server accepts. */
    public val MAX_TTL: Duration = JavaIdentityTokens.MAX_TTL

    public fun sign(
        externalId: String,
        workspaceId: String,
        ttl: Duration,
        secret: String,
        kid: String,
        issuedAt: Instant = Instant.now(),
    ): String = mapped { JavaIdentityTokens.sign(externalId, workspaceId, ttl, issuedAt, secret, kid) }
}
