package dev.msgmcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberRcsContentModels.*;

/**
 * Projections for head 81. An undeclared field is ignored; a status or exposure outside its closed
 * vocabulary, a slot past the declared ceiling of eight, a digest that is not a sha256 label,
 * or a page holding more rows than its own total claims exist is a protocol failure rather than
 * a value reinterpreted here.
 */
final class MemberRcsContentResults {
    private MemberRcsContentResults() {}
    private static final Set<String> PIN_FIELDS = Set.of("attachment_id", "slot", "asset_id",
        "digest", "released");
    private static final Set<String> REPLY_FIELDS = Set.of("id", "agency_id", "name", "keyword",
        "reply_text", "status", "version", "attachments");
    private static final Set<String> ENTRY_FIELDS = Set.of("id", "brand_id", "title", "body",
        "exposure", "version", "attachments");

    static ContentAttachment attachment(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(PIN_FIELDS));
        String id = Json.string(m, "attachment_id");
        Results.protocol(MemberResults.identifier(id));
        long slot = Json.number(m, "slot");
        Results.protocol(slot >= 1 && slot <= 8);
        String digest = Json.string(m, "digest");
        Results.protocol(digest.matches("sha256:[0-9a-f]{64}"));
        Object released = m.get("released");
        Results.protocol(released instanceof Boolean);
        return new ContentAttachment(id, (int) slot, new AssetRef(Json.string(m, "asset_id")),
            digest, (Boolean) released);
    }

    private static List<ContentAttachment> attachments(Map<String,Object> m) {
        Object rows = m.get("attachments");
        Results.protocol(rows instanceof List<?> && ((List<?>) rows).size() <= 6);
        List<ContentAttachment> out = new ArrayList<>();
        for (Object row : (List<?>) rows) out.add(attachment(Json.object(row)));
        return List.copyOf(out);
    }

    private static long version(Map<String,Object> m) {
        long version = Json.number(m, "version");
        Results.protocol(version >= 1);
        return version;
    }

    static AutoReply autoReply(Map<String,Object> m, String agency) {
        Results.protocol(m.keySet().containsAll(REPLY_FIELDS));
        Results.protocol(agency.equals(Json.string(m, "agency_id")));
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id));
        String name = Json.string(m, "name");
        String keyword = Json.string(m, "keyword");
        String text = Json.string(m, "reply_text");
        Results.protocol(name.length() <= 64 && keyword.length() <= 64 && text.length() <= 1000);
        AutoReplyStatus status = status(Json.string(m, "status"));
        return new AutoReply(id, agency, name, keyword, text, status, version(m), attachments(m));
    }

    private static AutoReplyStatus status(String value) {
        for (AutoReplyStatus status : AutoReplyStatus.values())
            if (status.name().equals(value)) return status;
        throw MsgmcpException.protocol();
    }

    private static FeedExposure exposure(String value) {
        for (FeedExposure exposure : FeedExposure.values())
            if (exposure.name().equals(value)) return exposure;
        throw MsgmcpException.protocol();
    }

    static AutoReplyPage autoReplies(Map<String,Object> m, String agency) {
        Results.protocol(m.keySet().containsAll(Set.of("items", "total")));
        long total = Json.number(m, "total");
        Results.protocol(total >= 0);
        Object rows = m.get("items");
        Results.protocol(rows instanceof List<?> && ((List<?>) rows).size() <= 100);
        List<AutoReply> items = new ArrayList<>();
        for (Object row : (List<?>) rows) items.add(autoReply(Json.object(row), agency));
        // A page holding more rows than the total claims exist contradicts itself.
        Results.protocol(items.size() <= total);
        return new AutoReplyPage(items, total);
    }

    static FeedEntry feedEntry(Map<String,Object> m, String brand) {
        Results.protocol(m.keySet().containsAll(ENTRY_FIELDS));
        Results.protocol(brand.equals(Json.string(m, "brand_id")));
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id));
        String title = Json.string(m, "title");
        String body = Json.string(m, "body");
        Results.protocol(title.length() <= 100 && body.length() <= 2000);
        FeedExposure exposure = exposure(Json.string(m, "exposure"));
        return new FeedEntry(id, brand, title, body, exposure, version(m), attachments(m));
    }

    static FeedPage feedEntries(Map<String,Object> m, String brand) {
        Results.protocol(m.keySet().containsAll(Set.of("items", "total")));
        long total = Json.number(m, "total");
        Results.protocol(total >= 0);
        Object rows = m.get("items");
        Results.protocol(rows instanceof List<?> && ((List<?>) rows).size() <= 100);
        List<FeedEntry> items = new ArrayList<>();
        for (Object row : (List<?>) rows) items.add(feedEntry(Json.object(row), brand));
        Results.protocol(items.size() <= total);
        return new FeedPage(items, total);
    }

    static AutoReplyDeletion deletion(Map<String,Object> m, String autoReplyId) {
        Results.protocol(m.keySet().containsAll(Set.of("id", "status")));
        Results.protocol(autoReplyId.equals(Json.string(m, "id")));
        // The only acknowledgement this route gives is the terminal status.
        Results.protocol("DELETED".equals(Json.string(m, "status")));
        return new AutoReplyDeletion(autoReplyId, AutoReplyStatus.DELETED);
    }

    static AttachmentRelease release(Map<String,Object> m, String attachmentId) {
        Results.protocol(m.keySet().containsAll(Set.of("attachment_id", "status")));
        Results.protocol(attachmentId.equals(Json.string(m, "attachment_id")));
        Results.protocol("RELEASED".equals(Json.string(m, "status")));
        return new AttachmentRelease(attachmentId, true);
    }
}
