package dev.msgmcp.kotlin

import dev.msgmcp.Models
import java.time.Instant

/** An accepted (or replayed) single send. `delivery_unknown` is a state, not a retry signal. */
public data class Message(
    val messageId: String,
    val state: String,
    val replayed: Boolean,
    val resolvedType: MessageType,
    val mode: Mode,
    val titleBytes: Long,
    val bodyBytes: Long,
    val mediaCount: Long,
    val recipientMask: String,
)

/** One recipient's status in a group answer. */
public data class MessageStatus(
    val messageId: String,
    val state: String,
    val resolvedType: MessageType,
    val mode: Mode,
    val titleBytes: Long,
    val bodyBytes: Long,
    val mediaCount: Long,
    val recipientMask: String,
)

public data class MessageGroup(val replayed: Boolean, val statuses: List<MessageStatus>)

public data class ComplianceWarning(val code: String, val severity: String)

public data class Preview(
    val resolvedType: MessageType,
    val title: String,
    val body: String,
    val titleBytes: Long,
    val bodyBytes: Long,
    val mediaCount: Long,
    val compositionDigest: String,
    val complianceWarnings: List<ComplianceWarning>,
) {
    override fun toString(): String = "Preview[redacted]"
}

public data class MediaAsset(val assetId: String, val mimeType: String, val byteCount: Long)

/** KRW at scale 2: [amountMinor] hundredths of a won. */
public data class Money(val currency: String, val scale: Int, val amountMinor: Long)

public data class WalletBalance(val posted: Money, val held: Money, val available: Money)

public data class Quote(
    val quoteId: String,
    val productCode: String,
    val quantity: Long,
    val unit: Money,
    val total: Money,
    val expiresAt: Instant,
    val replayed: Boolean,
)

public data class WalletEntry(val entryId: String, val delta: Money, val createdAt: Instant)

public data class WalletEntriesPage(val entries: List<WalletEntry>, val nextCursor: String?)

/** A validated page of message, sender or suppression rows as immutable JSON maps. */
public data class Page(val items: List<Map<String, Any?>>, val nextCursor: String?)

/** A bounded, validated XLSX download. */
public class Download internal constructor(bytes: ByteArray, public val filename: String, public val contentType: String) {
    private val content = bytes.clone()

    /** A copy of the workbook bytes. */
    public val bytes: ByteArray get() = content.clone()
    override fun toString(): String = "Download[filename=$filename]"
}

internal fun Models.Message.toKotlin() = Message(
    messageId(), state(), replayed(), resolvedType(), mode(), titleBytes(), bodyBytes(), mediaCount(), recipientMask(),
)

internal fun Models.MessageGroup.toKotlin() = MessageGroup(
    replayed(),
    statuses().map {
        MessageStatus(
            it.messageId(), it.state(), it.resolvedType(), it.mode(), it.titleBytes(), it.bodyBytes(),
            it.mediaCount(), it.recipientMask(),
        )
    },
)

internal fun Models.Preview.toKotlin() = Preview(
    resolvedType(), title(), body(), titleBytes(), bodyBytes(), mediaCount(), compositionDigest(),
    complianceWarnings().map { ComplianceWarning(it.code(), it.severity()) },
)

internal fun Models.MediaAsset.toKotlin() = MediaAsset(assetId(), mimeType(), byteCount())

internal fun Models.Money.toKotlin() = Money(currency(), scale(), amountMinor())

internal fun Models.WalletBalance.toKotlin() = WalletBalance(posted().toKotlin(), held().toKotlin(), available().toKotlin())

internal fun Models.Quote.toKotlin() = Quote(
    quoteId(), productCode(), quantity(), unit().toKotlin(), total().toKotlin(), expiresAt(), replayed(),
)

internal fun Models.WalletEntriesPage.toKotlin() = WalletEntriesPage(
    entries().map { WalletEntry(it.entryId(), it.delta().toKotlin(), it.createdAt()) },
    nextCursor(),
)

internal fun Models.Page.toKotlin() = Page(items(), nextCursor())

internal fun Models.Download.toKotlin() = Download(bytes(), filename(), contentType())
