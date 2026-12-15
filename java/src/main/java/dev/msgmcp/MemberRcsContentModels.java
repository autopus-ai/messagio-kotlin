package dev.msgmcp;

import java.util.List;
import java.util.Objects;

/**
 * Public types for head 81: an agency's auto-replies (RCC01-RCC03), a brand's news feed
 * (RCC06-RCC10) and the release of an attachment pin (RCC05 DELETE).
 *
 * {@link AssetRef} is the reason this file has a class rather than only records. Stored
 * attachment bytes are named by a reference the storage minted, and a bound attachment can
 * never be re-pointed at other bytes: re-binding mints a new pin and releases the old one,
 * which stays the only path to the old bytes. The reference therefore has no public
 * constructor - it is obtained by reading an attachment and passed back as it was read - so no
 * caller can assemble one and ask for a rebind the storage refuses.
 *
 * Nothing in this family is ever removed. A deleted auto-reply keeps its row with status
 * DELETED and a retired feed entry keeps its row with exposure RETIRED; both are terminal and
 * both stay readable, which is why each is a state on the record rather than an absent row.
 */
public final class MemberRcsContentModels {
    private MemberRcsContentModels() {}

    /** ACTIVE is answering inbound keywords; DELETED is terminal and still readable. */
    public enum AutoReplyStatus { ACTIVE, DELETED }
    /** DRAFT is exposed to nobody, PUBLISHED is live, RETIRED is terminal. */
    public enum FeedExposure { DRAFT, PUBLISHED, RETIRED }

    /**
     * A reference to stored attachment bytes. It carries no behaviour and cannot be
     * constructed by a caller: hold the one an attachment gave you and pass it on.
     */
    public static final class AssetRef {
        private final String value;
        AssetRef(String value) {
            MsgmcpException.require(value != null && !value.isEmpty() && value.length() <= 128);
            this.value = value;
        }
        /** The reference exactly as the storage minted it. */
        public String value() { return value; }
        @Override public boolean equals(Object other) {
            return other instanceof AssetRef ref && value.equals(ref.value);
        }
        @Override public int hashCode() { return Objects.hash(value); }
        @Override public String toString() { return "AssetRef[" + value + "]"; }
    }

    /** One attachment pin: its slot, the bytes it names, their digest and its release state. */
    public record ContentAttachment(String attachmentId, int slot, AssetRef asset, String digest,
        boolean released) {}

    /** The write shape of an auto-reply. An update replaces the whole form. */
    public record AutoReplyForm(String name, String keyword, String replyText) {}

    public record AutoReply(String id, String agencyId, String name, String keyword,
        String replyText, AutoReplyStatus status, long version, List<ContentAttachment> attachments) {
        public AutoReply { attachments = List.copyOf(attachments); }
    }

    /** The write shape of a news entry. */
    public record FeedForm(String title, String body) {}

    public record FeedEntry(String id, String brandId, String title, String body,
        FeedExposure exposure, long version, List<ContentAttachment> attachments) {
        public FeedEntry { attachments = List.copyOf(attachments); }
    }

    /** One bounded page. {@code total} counts what the same filter selects, not this page. */
    public record AutoReplyPage(List<AutoReply> items, long total) {
        public AutoReplyPage { items = List.copyOf(items); }
    }
    public record FeedPage(List<FeedEntry> items, long total) {
        public FeedPage { items = List.copyOf(items); }
    }

    /** The caller's page request. The limit is required: the route refuses a listing without one. */
    public record ContentPageQuery(int limit, Integer offset, Boolean live) {
        public ContentPageQuery(int limit) { this(limit, null, null); }
    }

    /** The acknowledgement of a deleted auto-reply. The status it names is terminal. */
    public record AutoReplyDeletion(String id, AutoReplyStatus status) {}
    /** The acknowledgement of a released pin. The bytes themselves are not deleted. */
    public record AttachmentRelease(String attachmentId, boolean released) {}
}
