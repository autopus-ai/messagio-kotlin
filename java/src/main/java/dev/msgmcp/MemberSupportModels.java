package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public value types for the member support inquiry family (SUP01-SUP03, SUP08-SUP10). The live
 * inquiry declares no retention field: only the SUP10 history projection carries one, so the two
 * are distinct records and cannot be produced by one another's projection.
 */
public final class MemberSupportModels {
    private MemberSupportModels() {}

    /**
     * The member's own live inquiry, as SUP01-SUP03 and SUP08 project it. The reply shape is the
     * one the SUP10 history already declares, so it is reused rather than restated.
     */
    public record MemberInquiry(String id, String body, String status, long version,
        List<Models.SupportReply> replies, Instant createdAt, Instant updatedAt,
        Instant repliedAt, long fileCount, List<Models.SupportAttachment> attachments) {
        public MemberInquiry {
            replies = List.copyOf(replies);
            attachments = List.copyOf(attachments);
        }
        @Override public String toString() { return "MemberInquiry[redacted]"; }
    }

    /**
     * SUP11 request: the caller's own SHA-256 of the bytes it will upload, with the declared
     * content type and byte size. No value is defaulted and none is minted by the client.
     */
    public record UploadRequest(String digest, String contentType, long byteSize) {}

    /**
     * SUP11 answer: exactly a content-addressed object key, an upload URL and the instant that
     * URL stops working. The URL is a credential, so toString never reveals it; never store it,
     * never log it and never use it after expiresAt - ask for a new target instead.
     */
    public record UploadTarget(String objectKey, String uploadUrl, Instant expiresAt) {
        @Override public String toString() { return "UploadTarget[redacted]"; }
    }

    /** The key one upload target issued, resubmitted with the inquiry it belongs to. */
    public record AttachmentInput(String objectKey, String contentType, long byteSize) {}

    /** SUP01: one bounded page of live inquiries. */
    public record MemberInquiryPage(List<MemberInquiry> items, String nextCursor) {
        public MemberInquiryPage { items = List.copyOf(items); }
    }

    /** SUP01 query. Every member is optional and is omitted from the URL when absent. */
    public record MemberInquiryQuery(Integer limit, String cursor, String status) {}
}
