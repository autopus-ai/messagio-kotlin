package dev.msgmcp.kotlin

import dev.msgmcp.Models
import dev.msgmcp.MsgmcpException
import dev.msgmcp.PostApprovalPendingException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * The sealed failure hierarchy, mapped one to one from the Java SDK's [MsgmcpException]. Like the
 * Java exception it carries only a closed kind, the HTTP status, a bounded refusal code and the
 * bounded identifiers the server stated (request id, gate reason, envelope, Retry-After, protocol
 * detail): never upstream text, a URL, request data, the credential or the original throwable.
 *
 * `when (error) { is MsgmcpError.Http.PostApprovalPending -> ...; is MsgmcpError.Http -> ... }`
 * is exhaustive over [Validation], [Http], [Network], [Aborted] and [Protocol].
 */
public sealed class MsgmcpError(
    kind: String,
    /** The HTTP status of an [Http] failure, otherwise null. */
    public val status: Int?,
    /** The declared refusal code the server (or local validation) stated, when recognised. */
    public val code: String?,
) : RuntimeException("msgmcp $kind error", null, false, true) {
    /** The request id the server stated (X-Request-Id first, then the envelope), or null. */
    public var requestId: String? = null
        internal set

    /** The gate's bounded reason token (`send_auth_required`, foreign access), or null. */
    public var reason: String? = null
        internal set

    /** The envelope a refusal arrived in: `p1`, `p2`, `error_string`, or null. */
    public var envelope: String? = null
        internal set

    /** The Retry-After seconds the server stated, or null. */
    public var retryAfter: Long? = null
        internal set

    /** For [Protocol]: the rule that refused the answer (`redirect`, `response_too_large`, ...). */
    public var detail: String? = null
        internal set

    /**
     * The Idempotency-Key the failed call sent (the caller's, or the UUID v4 the SDK generated for
     * an omitted optional key), or null. After an ambiguous failure call again with this key.
     */
    public var idempotencyKey: String? = null
        internal set

    /** How many attempts the call started, on a failure of a generated operation; otherwise null. */
    public var attempts: Int? = null
        internal set

    /** The input was refused locally and nothing was sent. CRM refusals carry the contract code. */
    public class Validation internal constructor(code: String?) : MsgmcpError("validation", null, code)

    /** The server answered with a refusal status. */
    public sealed class Http(status: Int, code: String?) : MsgmcpError("http", status, code) {
        /** Any refusal without a dedicated subtype; branch on [code]. */
        public class Refused internal constructor(status: Int, code: String?) : Http(status, code)

        /**
         * A send held for a workspace OWNER or ADMIN (사후승인): nothing was sent. Status 202,
         * code `post_approval_pending`.
         */
        public class PostApprovalPending internal constructor(
            public val approvalId: String,
            /** When the held send expires unsent, as an RFC 3339 instant. */
            public val expiresAt: String,
            /** True when this answer replays a hold an earlier request with the same key created. */
            public val replayed: Boolean = false,
        ) : Http(202, "post_approval_pending")

        /** The workspace has not opted in to message body search. */
        public class BodySearchNotEnabled internal constructor(status: Int) : Http(status, "body_search_not_enabled")
    }

    /**
     * No complete answer arrived. After a mutation the outcome is unknown: reconcile with the
     * same idempotency key ([idempotencyKey]), never with a new one.
     */
    public class Network internal constructor() : MsgmcpError("network", null, null)

    /** The calling thread was interrupted before an answer arrived. */
    public class Aborted internal constructor() : MsgmcpError("aborted", null, null)

    /** The answer did not match the declared contract; a refused redirect keeps its status. */
    public class Protocol internal constructor(status: Int? = null) : MsgmcpError("protocol", status, null)
}

/** Maps a Java SDK failure onto the sealed hierarchy. */
internal fun MsgmcpException.toKotlin(): MsgmcpError {
    val status = status().takeIf { it != 0 }
    val error = when (kind()!!) {
        MsgmcpException.Kind.VALIDATION -> MsgmcpError.Validation(code())
        MsgmcpException.Kind.NETWORK -> MsgmcpError.Network()
        MsgmcpException.Kind.ABORTED -> MsgmcpError.Aborted()
        MsgmcpException.Kind.PROTOCOL -> MsgmcpError.Protocol(status)
        MsgmcpException.Kind.HTTP -> when (this) {
            is PostApprovalPendingException -> MsgmcpError.Http.PostApprovalPending(approvalId(), expiresAt(), replayed())
            is Models.BodySearchNotEnabled -> MsgmcpError.Http.BodySearchNotEnabled(status ?: 0)
            else -> MsgmcpError.Http.Refused(status ?: 0, code())
        }
    }
    error.requestId = requestId()
    error.reason = reason()
    error.envelope = envelope()
    error.retryAfter = retryAfter()
    error.detail = detail()
    error.idempotencyKey = idempotencyKey()
    error.attempts = attempts()
    return error
}

/** Runs a synchronous Java call, translating its failure. */
internal inline fun <T> mapped(block: () -> T): T =
    try {
        block()
    } catch (failure: MsgmcpException) {
        throw failure.toKotlin()
    }

/**
 * Runs a blocking Java call on [dispatcher]. Cancelling the coroutine interrupts the calling
 * thread, which the Java SDK honours by cancelling the pending HTTP exchange; the caller then sees
 * the coroutine's own CancellationException rather than [MsgmcpError.Aborted].
 */
internal suspend fun <T> blocking(dispatcher: CoroutineDispatcher, block: () -> T): T =
    withContext(dispatcher) {
        try {
            runInterruptible { mapped(block) }
        } catch (aborted: MsgmcpError.Aborted) {
            ensureActive()
            throw aborted
        }
    }
