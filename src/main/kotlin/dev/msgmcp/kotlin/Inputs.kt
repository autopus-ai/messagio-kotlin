package dev.msgmcp.kotlin

import dev.msgmcp.Models
import java.time.Instant

/** The Java SDK's wire enums, used unchanged so values can never drift between the two. */
public typealias Classification = Models.Classification
public typealias Mode = Models.Mode
public typealias MessageType = Models.MessageType
public typealias MessageSort = Models.MessageSort

/** One message to one recipient (E.164). `toString` never shows the recipient or content. */
public data class Composition(
    val senderId: String,
    val recipient: String,
    val body: String,
    val requestedType: MessageType = MessageType.SMS,
    val classification: Classification = Classification.TRANSACTIONAL,
    val mode: Mode = Mode.NORMAL,
    val title: String? = null,
    val variables: Map<String, String> = emptyMap(),
    val assetId: String? = null,
) {
    override fun toString(): String = "Composition[redacted]"
    internal fun toJava() =
        Models.Composition(senderId, recipient, classification, mode, requestedType, title, body, variables, assetId)
}

/** A mutable builder for [Composition]; see [composition]. */
public class CompositionBuilder {
    public var senderId: String? = null
    public var recipient: String? = null
    public var body: String? = null
    public var requestedType: MessageType = MessageType.SMS
    public var classification: Classification = Classification.TRANSACTIONAL
    public var mode: Mode = Mode.NORMAL
    public var title: String? = null
    public var assetId: String? = null
    public val variables: MutableMap<String, String> = linkedMapOf()

    /** Adds one template variable. */
    public fun variable(name: String, value: String) {
        variables[name] = value
    }

    internal fun build(): Composition = mapped {
        Composition(
            senderId ?: throw MsgmcpError.Validation(null),
            recipient ?: throw MsgmcpError.Validation(null),
            body ?: throw MsgmcpError.Validation(null),
            requestedType, classification, mode, title, variables.toMap(), assetId,
        )
    }
}

/** `composition { senderId = "..."; recipient = "+8210..."; body = "Hello" }` */
public fun composition(configure: CompositionBuilder.() -> Unit): Composition =
    CompositionBuilder().apply(configure).build()

public data class RecipientVariables(val recipient: String, val variables: Map<String, String> = emptyMap()) {
    override fun toString(): String = "RecipientVariables[redacted]"
}

/** One to a hundred distinct recipients that each own their variables, under one key. */
public data class GroupComposition(
    val senderId: String,
    val recipients: List<RecipientVariables>,
    val body: String,
    val requestedType: MessageType = MessageType.SMS,
    val classification: Classification = Classification.TRANSACTIONAL,
    val mode: Mode = Mode.NORMAL,
    val title: String? = null,
    val assetId: String? = null,
) {
    override fun toString(): String = "GroupComposition[redacted]"
    internal fun toJava() = Models.GroupComposition(
        senderId, recipients.map { Models.RecipientVariables(it.recipient, it.variables) },
        classification, mode, requestedType, title, body, assetId,
    )
}

/** An explicit page request; callers ask for each next page themselves. */
public data class PageQuery(val limit: Int? = null, val cursor: String? = null) {
    internal fun toJava() = Models.PageQuery(limit, cursor)
}

/** A half-open window of at most 31 days with optional state and channel filters. */
public data class MessageFilter(
    val from: Instant,
    val to: Instant,
    val status: String? = null,
    val type: MessageType? = null,
) {
    internal fun toJava() = Models.MessageFilter(from, to, status, type)
}

/** A closed monthly window ending at [until]; [months] is 1-12 (server default 1). */
public data class MetricsWindow(val until: Instant, val months: Int? = null, val type: MessageType? = null) {
    internal fun toJava() = Models.MetricsWindow(until, months, type)
}

public data class SuppressionQuery(val senderId: String? = null, val limit: Int? = null, val cursor: String? = null) {
    internal fun toJava() = Models.SuppressionQuery(senderId, limit, cursor)
}

/** `message.sms` or `message.lms`, quantity 1-1,000,000. */
public data class QuoteInput(val productCode: String, val quantity: Long) {
    internal fun toJava() = Models.QuoteInput(productCode, quantity)
}

public data class WalletEntriesQuery(val limit: Int? = null, val cursor: String? = null) {
    internal fun toJava() = Models.WalletEntriesQuery(limit, cursor)
}
