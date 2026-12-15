package dev.msgmcp.kotlin

import dev.msgmcp.CrmIngestApi
import dev.msgmcp.CrmIngestModels
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.time.Instant

/** One event or identity item; a batch may mix both. */
public sealed interface CrmItem

/** A named event. A null [eventId] or [timestamp] is minted by the client and returned. */
public data class Track(
    val event: String,
    val userId: String? = null,
    val anonymousId: String? = null,
    val eventId: String? = null,
    val timestamp: Instant? = null,
    val properties: Map<String, Any?>? = null,
    val context: Map<String, Any?>? = null,
) : CrmItem

public enum class ConsentValue { GRANTED, DENIED }

/** A null member leaves that consent unchanged; at least one must be stated. */
public data class Consent(val analytics: ConsentValue? = null, val marketing: ConsentValue? = null)

/** Profile traits and consent. */
public data class Identify(
    val userId: String? = null,
    val anonymousId: String? = null,
    val eventId: String? = null,
    val timestamp: Instant? = null,
    val traits: Map<String, Any?>? = null,
    val consent: Consent? = null,
    val context: Map<String, Any?>? = null,
) : CrmItem

/** A refused item: [index] points into the caller's list, [code] is the contract code. */
public data class Rejection(val index: Int, val code: String)

public data class SingleResult(val accepted: Int, val duplicate: Int, val rejected: List<Rejection>, val eventId: String)

/** [unsent] lists caller indexes never delivered because a request failed as a whole; [error] is that failure. */
public data class BatchResult(
    val accepted: Int,
    val duplicate: Int,
    val rejected: List<Rejection>,
    val eventIds: List<String>,
    val unsent: List<Int>,
    val error: MsgmcpError?,
)

private fun ConsentValue?.toJava() = this?.let { CrmIngestModels.ConsentValue.valueOf(it.name) }

private fun CrmItem.toJava(): CrmIngestModels.Item = when (this) {
    is Track -> CrmIngestModels.Track(event, userId, anonymousId, eventId, timestamp, properties, context)
    is Identify -> CrmIngestModels.Identify(
        userId, anonymousId, eventId, timestamp, traits,
        consent?.let { CrmIngestModels.Consent(it.analytics.toJava(), it.marketing.toJava()) }, context,
    )
}

private fun List<CrmIngestModels.Rejection>.toKotlin() = map { Rejection(it.index(), it.code()) }

/**
 * CRM track / identify / batch with a secret ingest key (`msk_ev_<id>.<secret>`), delegated to the
 * Java SDK's [CrmIngestApi]: the same local precedence checks, 500-item / 512 KB batch cutting
 * and opt-in retry rule ([maxRetries] 0-10 retries of 429, 5xx and network failures).
 */
public class CrmIngest(
    origin: String,
    secretKey: String,
    maxRetries: Int = 0,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val java: CrmIngestApi = mapped { CrmIngestApi(origin, secretKey, maxRetries) }

    /** POST /v1/track. A locally refused item raises [MsgmcpError.Validation] with its code. */
    public suspend fun track(item: Track): SingleResult = single { java.track(item.toJava() as CrmIngestModels.Track) }

    /** POST /v1/identify. */
    public suspend fun identify(item: Identify): SingleResult =
        single { java.identify(item.toJava() as CrmIngestModels.Identify) }

    private suspend fun single(block: () -> CrmIngestModels.SingleResult): SingleResult = blocking(dispatcher) {
        val r = block()
        SingleResult(r.accepted(), r.duplicate(), r.rejected().toKotlin(), r.eventId())
    }

    /** POST /v1/batch, cut into as many requests as the caps require. */
    public suspend fun batch(items: List<CrmItem>): BatchResult = blocking(dispatcher) {
        val r = java.batch(items.map { it.toJava() })
        BatchResult(
            r.accepted(), r.duplicate(), r.rejected().toKotlin(), r.eventIds(), r.unsent(), r.error()?.toKotlin(),
        )
    }

    override fun toString(): String = "CrmIngest[credentials=redacted]"
}
