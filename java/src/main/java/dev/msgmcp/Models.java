package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.AdvertisingModels.*;

/** Immutable public request/response values. */
public final class Models {
    private Models() {}
    public enum Classification { TRANSACTIONAL, ADVERTISEMENT }
    public enum Mode { NORMAL, TEST }
    /**
     * Composition requests use SMS, LMS, MMS or AUTO; the reporting axes additionally accept
     * every other channel the contract declares, which the store can hold and report on.
     */
    public enum MessageType { SMS, LMS, MMS, AUTO, ALIMTALK, FRIENDTALK, RCS, NAVERTALK }
    /** The page order: the default identifier order, or newest first. */
    public enum MessageSort { IDENTIFIER, RECENT }
    /** The axis one bounded aggregate groups on. */
    public enum AggregateDimension { DAY, SENDER }
    /**
     * One compose request addresses either a single recipient with an optional shared variable
     * set, or a bounded list of recipients that each own their variables. The union is sealed
     * over the two forms, and neither record declares the other's fields, so one call site can
     * never supply both and a shared variable set can never sit beside the list.
     */
    public sealed interface MessageRequest permits Composition, GroupComposition {
        String senderId();
        Classification classification();
        Mode mode();
        MessageType requestedType();
        String title();
        String body();
        String assetId();
        /** The advertising request fields; null or all-null keeps the server defaults. */
        AdOptions advertising();
    }
    public record Composition(String senderId, String recipient, Classification classification,
        Mode mode, MessageType requestedType, String title, String body, Map<String, String> variables, String assetId,
        AdOptions advertising) implements MessageRequest {
        public Composition { variables = variables == null ? Map.of() : Map.copyOf(variables); }
        /** The shape without advertising options, kept so existing callers still compile. */
        public Composition(String senderId, String recipient, Classification classification, Mode mode,
            MessageType requestedType, String title, String body, Map<String, String> variables, String assetId) {
            this(senderId, recipient, classification, mode, requestedType, title, body, variables, assetId, null);
        }
        @Override public String toString() { return "Composition[redacted]"; }
    }
    public record RecipientVariables(String recipient, Map<String, String> variables) {
        public RecipientVariables { variables = variables == null ? Map.of() : Map.copyOf(variables); }
        @Override public String toString() { return "RecipientVariables[redacted]"; }
    }
    public record GroupComposition(String senderId, List<RecipientVariables> recipients,
        Classification classification, Mode mode, MessageType requestedType, String title, String body,
        String assetId, AdOptions advertising) implements MessageRequest {
        public GroupComposition { recipients = recipients == null ? List.of() : List.copyOf(recipients); }
        /** The shape without advertising options, kept so existing callers still compile. */
        public GroupComposition(String senderId, List<RecipientVariables> recipients, Classification classification,
            Mode mode, MessageType requestedType, String title, String body, String assetId) {
            this(senderId, recipients, classification, mode, requestedType, title, body, assetId, null);
        }
        @Override public String toString() { return "GroupComposition[redacted]"; }
    }
    public record PageQuery(Integer limit, String cursor) {}
    public record MessageFilter(Instant from, Instant to, String status, MessageType type) {}
    public record MetricsWindow(Instant until, Integer months, MessageType type) {}
    public record SuppressionQuery(String senderId, Integer limit, String cursor) {}
    public record QuoteInput(String productCode, long quantity) {}
    public record WalletEntriesQuery(Integer limit, String cursor) {}
    public record SenderCreateInput(String canonicalSender) {
        @Override public String toString() { return "SenderCreateInput[redacted]"; }
    }
    public record SenderQuery(Integer limit, String cursor) {}
    public record SuppressionCreateInput(String senderId, String recipient) {
        @Override public String toString() { return "SuppressionCreateInput[redacted]"; }
    }
    public record SuppressionReleaseInput(long expectedVersion) {}
    public record Sender(String senderId, String senderMask, String registrationStatus,
        long registrationVersion, String reviewState, long policyVersion, String effectiveState) {}
    public record SenderHistoryEntry(long policyVersion, String operation, String reason,
        String registrationStatus, String reviewState, String effectiveState) {}
    public record SenderHistoryPage(List<SenderHistoryEntry> events, String nextCursor) {
        public SenderHistoryPage { events = List.copyOf(events); }
    }
    public record Suppression(String suppressionId, String senderId, String recipientMask,
        String source, String state, long version) {}
    /**
     * An accepted single send. deferral is set only when a night deferral reserved it (state
     * scheduled); advertising and price are present only on an ADVERTISEMENT or priced answer.
     */
    public record Message(String messageId, String state, boolean replayed, MessageType resolvedType,
        Mode mode, long titleBytes, long bodyBytes, long mediaCount, String recipientMask, Deferral deferral,
        List<ComplianceWarning> complianceWarnings, AdvertisingComposition advertising, MessagePrice price) {
        public Message { complianceWarnings = complianceWarnings == null ? List.of() : List.copyOf(complianceWarnings); }
        /** The pre-advertising shape, kept so existing callers still compile. */
        public Message(String messageId, String state, boolean replayed, MessageType resolvedType,
            Mode mode, long titleBytes, long bodyBytes, long mediaCount, String recipientMask) {
            this(messageId, state, replayed, resolvedType, mode, titleBytes, bodyBytes, mediaCount, recipientMask,
                null, List.of(), null, null);
        }
    }
    /**
     * One accepted message of a group send. It is the single-send answer without the replay
     * flag, which the group answer carries once for the whole request. An ADVERTISEMENT
     * recipient the consent rules skip is state excluded with only its mask: the identifier,
     * type and mode are null and the counts zero.
     */
    public record MessageStatus(String messageId, String state, MessageType resolvedType,
        Mode mode, long titleBytes, long bodyBytes, long mediaCount, String recipientMask) {}
    /**
     * The answer of a group send: one masked status per recipient in request order, and no
     * message identifier of its own, because the request produced one message per recipient.
     */
    public record MessageGroup(boolean replayed, List<MessageStatus> statuses, Deferral deferral,
        List<ComplianceWarning> complianceWarnings) {
        public MessageGroup {
            statuses = List.copyOf(statuses);
            complianceWarnings = complianceWarnings == null ? List.of() : List.copyOf(complianceWarnings);
        }
        public MessageGroup(boolean replayed, List<MessageStatus> statuses) { this(replayed, statuses, null, List.of()); }
    }
    /**
     * One message of any stored channel, as the status route serves it on a deployment that
     * carries the channel-aware detail boundary: the safe row plus the stored channel axis, the
     * delivery classification, the send group when the row has one, and the Alimtalk contract
     * version for a Kakao Alimtalk row. It carries no content, only the body's byte count, and
     * that count is bounded by its own channel's contract ceiling.
     *
     * <p>Kakao and RCS coverage begins at message store migration head 65, so an older row of
     * those channels is answered as not found and this read is not complete history for them.
     */
    public record MessageDetail(String messageId, String state, MessageType resolvedType,
        String mode, String recipientMask, long titleBytes, long bodyBytes, long mediaCount,
        Instant createdAt, String channel, String classification,
        java.util.Optional<String> messageGroupId,
        java.util.Optional<String> alimtalkContractVersion) {}
    /**
     * The workspace has not opted in to message body search, so the content axis cannot be
     * answered at all: it is refused rather than served an empty page, which would read as "no
     * message said that". The query itself was well formed, which is why this is not a
     * validation failure; it still reports the HTTP kind, so an existing catch keeps working.
     */
    public static final class BodySearchNotEnabled extends MsgmcpException {
        private static final long serialVersionUID = 1L;
        BodySearchNotEnabled(int status) { super(Kind.HTTP, status, "body_search_not_enabled"); }
    }
    /**
     * A previewed composition. complianceWarnings carries the advisory advertising findings for
     * the composed body (codes such as ad_prefix_missing or ad_night_window); it is empty when the
     * server reported none. ADVISORY never stops the send; ENFORCED names a finding acceptance
     * already refuses.
     */
    public record Preview(MessageType resolvedType, String title, String body, long titleBytes,
        long bodyBytes, long mediaCount, String compositionDigest, List<ComplianceWarning> complianceWarnings,
        List<String> adKeywords, AdvertisingComposition advertising, MessagePrice price) {
        public Preview {
            complianceWarnings = complianceWarnings == null ? List.of() : List.copyOf(complianceWarnings);
            adKeywords = adKeywords == null ? List.of() : List.copyOf(adKeywords);
        }
        /** The pre-advertising shape, kept so existing callers still compile. */
        public Preview(MessageType resolvedType, String title, String body, long titleBytes,
            long bodyBytes, long mediaCount, String compositionDigest, List<ComplianceWarning> complianceWarnings) {
            this(resolvedType, title, body, titleBytes, bodyBytes, mediaCount, compositionDigest, complianceWarnings,
                List.of(), null, null);
        }
        /** The pre-warning shape, kept so existing callers still compile. */
        public Preview(MessageType resolvedType, String title, String body, long titleBytes,
            long bodyBytes, long mediaCount, String compositionDigest) {
            this(resolvedType, title, body, titleBytes, bodyBytes, mediaCount, compositionDigest, List.of());
        }
        @Override public String toString() { return "Preview[redacted]"; }
    }
    public record ComplianceWarning(String code, String severity) {}
    public record MediaAsset(String assetId, String mimeType, long byteCount) {}
    public record Money(String currency, int scale, long amountMinor) {}
    public record WalletBalance(Money posted, Money held, Money available) {}
    public record Quote(String quoteId, String productCode, long quantity, Money unit, Money total,
        Instant expiresAt, boolean replayed) {}
    public record WalletEntry(String entryId, Money delta, Instant createdAt) {}
    public record WalletEntriesPage(List<WalletEntry> entries, String nextCursor) {
        public WalletEntriesPage { entries = List.copyOf(entries); }
    }
    public record Page(List<Map<String, Object>> items, String nextCursor) {
        public Page { items = List.copyOf(items); }
    }
    public record Download(byte[] bytes, String filename, String contentType) {
        public Download { bytes = bytes.clone(); }
        @Override public byte[] bytes() { return bytes.clone(); }
        @Override public String toString() { return "Download[filename=" + filename + "]"; }
    }
    public record KakaoGroupAssignment(String id, String profileId, String groupId, String state,
        long version, Instant createdAt, Instant updatedAt) {}
    public record KakaoGroupAssignmentPage(List<KakaoGroupAssignment> assignments, String nextAfterGroupId) {
        public KakaoGroupAssignmentPage { assignments = List.copyOf(assignments); }
    }
    public record KakaoGroupAssignmentQuery(Integer limit, String afterGroupId) {}
    /**
     * A stored instrument projection: never a billing key or a provider payload.
     *
     * <p>A card and a bank account are two kinds of one family. They share the cap of five,
     * the one-PRIMARY rule and the compare-and-set version, and differ only in the single
     * field their kind projects, so the union is sealed over the kind: a caller switches on
     * it and can only reach {@code cardCompany} on a card and {@code bankCode} on an account.
     */
    public sealed interface PaymentMethod permits CardInstrument, AccountInstrument {
        String id();
        String role();
        String maskedNumber();
        Instant registeredAt();
        long version();
        /** True when a verification debit could not be reversed. Only a card can report one. */
        boolean verificationWarning();
    }
    public record CardInstrument(String id, String role, String cardCompany, String maskedNumber,
        Instant registeredAt, long version, boolean verificationWarning) implements PaymentMethod {}
    /**
     * The account kind. Its registration is the customer authentication, so there is no probe
     * debit that could fail to reverse and {@link #verificationWarning()} is always false.
     */
    public record AccountInstrument(String id, String role, String bankCode, String maskedNumber,
        Instant registeredAt, long version) implements PaymentMethod {
        @Override public boolean verificationWarning() { return false; }
    }
    public record PaymentMethodList(List<PaymentMethod> methods) {
        public PaymentMethodList { methods = List.copyOf(methods); }
    }
    /** What a send restriction stops. NONE is the unrestricted read. */
    public enum RestrictionScope { NONE, ADVERTISING, ALL }
    /**
     * The member's own view of the report-restriction ladder. It carries what is stopped, the
     * code a stopped send is refused with, the report type counted, the member's own count
     * since its last release, the rung that count crossed and how many distinct operators a
     * release takes. Nothing about the complainant and no operator deliberation appears here.
     */
    public record SendRestriction(boolean restricted, RestrictionScope scope, String code,
        String countedType, long reportCount, long thresholdAt, int releaseOperators,
        boolean releasePending) {}
    /** One of the three elements an advertising body must carry. */
    public enum AdvertisingElement { AD_PREFIX, UNSUBSCRIBE_NUMBER, COMPANY_NAME }
    /** WARN accepts an incomplete label and still sends; ENFORCE refuses it at write time. */
    public enum AdvertisingStage { WARN, ENFORCE }
    /**
     * The server's computed advertising-label state, carried by every fallback read and by the
     * answer that accepts a fallback configuration. It is read, never derived: a client holds
     * the body but not the rule, and {@code missing} names exactly what to add.
     */
    public record AdvertisingCompliance(boolean required, boolean complete,
        List<AdvertisingElement> missing, boolean enforced, AdvertisingStage stage) {
        public AdvertisingCompliance { missing = List.copyOf(missing); }
    }
    /**
     * One visible attachment of an inquiry or a reply. The stored object key is never
     * projected: a read mints a fresh download URL instead, valid only until
     * downloadExpiresAt. The URL is a credential, so toString never reveals it.
     */
    public record SupportAttachment(String id, String contentType, long byteSize,
        Instant createdAt, String downloadUrl, Instant downloadExpiresAt) {
        @Override public String toString() { return "SupportAttachment[redacted]"; }
    }
    public record SupportReply(String id, String body, Instant createdAt, long fileCount,
        List<SupportAttachment> attachments) {
        public SupportReply { attachments = List.copyOf(attachments); }
        @Override public String toString() { return "SupportReply[redacted]"; }
    }
    public record SupportHistoryEntry(String id, String body, String status, long version,
        List<SupportReply> replies, Instant createdAt, Instant updatedAt, Instant repliedAt,
        String retention, long fileCount, List<SupportAttachment> attachments) {
        public SupportHistoryEntry {
            replies = List.copyOf(replies);
            attachments = List.copyOf(attachments);
        }
        @Override public String toString() { return "SupportHistoryEntry[redacted]"; }
    }
    public record SupportHistoryPage(List<SupportHistoryEntry> items, String nextCursor) {
        public SupportHistoryPage { items = List.copyOf(items); }
    }
    public record SupportHistoryQuery(Integer limit, String cursor) {}
}
