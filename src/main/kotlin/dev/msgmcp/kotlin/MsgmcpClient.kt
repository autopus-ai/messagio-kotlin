package dev.msgmcp.kotlin

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.time.Instant
import dev.msgmcp.MsgmcpClient as JavaClient
import dev.msgmcp.RetryOptions

/**
 * The API-key client as suspend functions. Every call is delegated to the Java SDK's
 * [dev.msgmcp.MsgmcpClient] on [dispatcher] (default [Dispatchers.IO]), so origins, paths,
 * validation, bounds and response checks are exactly the Java SDK's. It retries only the calls the
 * contract marks safe ([retryOptions]) and never follows redirects: after an ambiguous mutation
 * failure, reconcile with the same persisted key.
 * Cancelling the coroutine cancels the pending HTTP exchange.
 */
public class MsgmcpClient(
    publicOrigin: String,
    p5Origin: String,
    apiKey: String,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    retryOptions: RetryOptions = RetryOptions.DEFAULT,
) {
    private val java: JavaClient = mapped { JavaClient(publicOrigin, p5Origin, apiKey, retryOptions) }

    private suspend fun <T> call(block: JavaClient.() -> T): T = blocking(dispatcher) { java.block() }

    /** POST /v1/messages (P5). The idempotency key is required and must be persisted. */
    public suspend fun send(input: Composition, idempotencyKey: String): Message =
        call { send(input.toJava(), idempotencyKey).toKotlin() }

    /** The group form of POST /v1/messages: one masked status per recipient, in order. */
    public suspend fun send(input: GroupComposition, idempotencyKey: String): MessageGroup =
        call { send(input.toJava(), idempotencyKey).toKotlin() }

    /** POST /v1/messages/preview (P5). */
    public suspend fun preview(input: Composition): Preview = call { preview(input.toJava()).toKotlin() }

    /** GET /v1/messages/{id} (P5). */
    public suspend fun getMessage(id: String): Message = call { getMessage(id).toKotlin() }

    /** GET /v1/messages (P5), paged by `after_id`. */
    public suspend fun listMessages(query: PageQuery = PageQuery()): Page =
        call { listMessages(query.toJava()).toKotlin() }

    /**
     * GET /v1/messages/search (P5). [bodyContains] is the opt-in body axis (2-100 characters);
     * a workspace without the opt-in raises [MsgmcpError.Http.BodySearchNotEnabled].
     */
    public suspend fun searchMessages(
        filter: MessageFilter,
        query: PageQuery = PageQuery(),
        sort: MessageSort = MessageSort.IDENTIFIER,
        bodyContains: String? = null,
    ): Page = call { searchMessages(filter.toJava(), query.toJava(), sort, bodyContains).toKotlin() }

    /** GET /v1/messages/summary (P5): checked state counts and channel slices. */
    public suspend fun summarizeMessages(filter: MessageFilter): Map<String, Any?> =
        call { summarizeMessages(filter.toJava()) }

    /** GET /v1/messages/metrics (P5): one checked row per month. */
    public suspend fun messageMetrics(window: MetricsWindow): Map<String, Any?> =
        call { messageMetrics(window.toJava()) }

    /** GET /v1/messages/export (P5): the validated message result workbook. */
    public suspend fun exportMessages(filter: MessageFilter): Download =
        call { exportMessages(filter.toJava()).toKotlin() }

    /** POST /v1/media (P5): one JPEG of at most 200,000 bytes. */
    public suspend fun createMedia(bytes: ByteArray, idempotencyKey: String): MediaAsset =
        call { createMedia(bytes, idempotencyKey).toKotlin() }

    /** GET /v1/media/{id} (P5). */
    public suspend fun getMedia(id: String): MediaAsset = call { getMedia(id).toKotlin() }

    /** GET /v1/senders (public), paged by `cursor`. */
    public suspend fun listSenders(query: PageQuery = PageQuery()): Page =
        call { listSenders(query.toJava()).toKotlin() }

    /** GET /v1/suppressions (public). */
    public suspend fun listSuppressions(query: SuppressionQuery = SuppressionQuery()): Page =
        call { listSuppressions(query.toJava()).toKotlin() }

    /** GET /v1/wallet/balance (public). */
    public suspend fun getWalletBalance(): WalletBalance = call { getWalletBalance().toKotlin() }

    /** GET /v1/pricing/rates (public). */
    public suspend fun getCurrentPricing(): Map<String, Any?> = call { getCurrentPricing() }

    /** POST /v1/pricing/quotes (public). Creation does not debit the wallet. */
    public suspend fun createQuote(input: QuoteInput, idempotencyKey: String): Quote =
        call { createQuote(input.toJava(), idempotencyKey).toKotlin() }

    /** GET /v1/wallet/entries (public). */
    public suspend fun listWalletEntries(query: WalletEntriesQuery = WalletEntriesQuery()): WalletEntriesPage =
        call { listWalletEntries(query.toJava()).toKotlin() }

    /** GET /v1/wallet/entries/export (public) for `[from, until)`. */
    public suspend fun exportWalletEntries(from: Instant, until: Instant): Download =
        call { exportWalletEntries(from, until).toKotlin() }

    override fun toString(): String = "MsgmcpClient[credentials=redacted]"
}
