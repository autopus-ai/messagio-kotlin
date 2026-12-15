package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberSupportModels.*;
import static dev.msgmcp.Models.SupportAttachment;
import static dev.msgmcp.Models.SupportReply;

/**
 * Projections for the member support inquiry routes. A member this client does not declare is ignored and never projected (forward compatibility).
 * The live inquiry has no retention field, so a retention a body carries is dropped.
 */
final class MemberSupportResults {
    private MemberSupportResults() {}

    static final Set<String> STATES = Set.of("STANDBY", "IN_PROGRESS", "FINISHED");
    static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "application/pdf");
    static final int FILE_LIMIT = 5;
    static final long FILE_BYTES_LIMIT = 10485760L;
    private static final Set<String> REQUIRED = Set.of("id", "body", "status", "version",
        "replies", "created_at", "updated_at", "file_count", "attachments");
    private static final Set<String> ATTACHMENT = Set.of("id", "content_type", "byte_size",
        "created_at", "download_url", "download_expires_at");

    static void body(String value) {
        Results.protocol(!value.isEmpty() && value.codePointCount(0, value.length()) <= 10000
            && value.indexOf(0) < 0);
    }

    /** A read mints a fresh download URL per attachment; the stored object key never appears. */
    private static SupportAttachment attachment(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(ATTACHMENT));
        String id = Json.string(m, "id"), type = Json.string(m, "content_type");
        String url = Json.string(m, "download_url");
        long size = Json.number(m, "byte_size");
        Results.protocol(MemberResults.identifier(id) && CONTENT_TYPES.contains(type)
            && size >= 1 && size <= FILE_BYTES_LIMIT
            && url.startsWith("https://") && url.length() <= 4096);
        return new SupportAttachment(id, type, size, Results.instant(Json.string(m, "created_at")),
            url, Results.instant(Json.string(m, "download_expires_at")));
    }

    /**
     * The parent's file count counts the attachments the read makes visible: a hidden
     * attachment leaves the list and takes the count with it, so a disagreeing count is drift.
     */
    static List<SupportAttachment> files(Map<String,Object> m) {
        long count = Json.number(m, "file_count");
        Results.protocol(count >= 0 && count <= FILE_LIMIT && m.get("attachments") instanceof List<?>);
        List<?> rows = (List<?>) m.get("attachments");
        Results.protocol(rows.size() == count);
        List<SupportAttachment> files = new ArrayList<>(rows.size());
        Set<String> seen = new java.util.LinkedHashSet<>();
        for (Object row : rows) {
            SupportAttachment file = attachment(row);
            Results.protocol(seen.add(file.id()));
            files.add(file);
        }
        return files;
    }

    /** SUP11 answer: exactly the declared three fields, nothing that names stored storage. */
    static UploadTarget uploadTarget(Map<String,Object> m) {
        Results.protocol(m.containsKey("object_key")
            && m.containsKey("upload_url") && m.containsKey("expires_at"));
        String key = Json.string(m, "object_key"), url = Json.string(m, "upload_url");
        Results.protocol(key.matches("[!-~]{1,255}")
            && url.startsWith("https://") && url.length() <= 4096);
        return new UploadTarget(key, url, Results.instant(Json.string(m, "expires_at")));
    }

    static SupportReply reply(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.containsKey("id") && m.containsKey("created_at"));
        String id = Json.string(m, "id"), text = Json.string(m, "body");
        Results.protocol(MemberResults.identifier(id));
        body(text);
        return new SupportReply(id, text, Results.instant(Json.string(m, "created_at")),
            Json.number(m, "file_count"), files(m));
    }

    static MemberInquiry inquiry(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(REQUIRED));
        String id = Json.string(m, "id"), text = Json.string(m, "body");
        String status = Json.string(m, "status");
        long version = Json.number(m, "version");
        Results.protocol(MemberResults.identifier(id) && STATES.contains(status) && version >= 1
            && m.get("replies") instanceof List<?>);
        body(text);
        List<SupportReply> replies = new ArrayList<>();
        for (Object row : (List<?>) m.get("replies")) replies.add(reply(row));
        Instant replied = m.containsKey("replied_at")
            ? Results.instant(Json.string(m, "replied_at")) : null;
        return new MemberInquiry(id, text, status, version, replies,
            Results.instant(Json.string(m, "created_at")),
            Results.instant(Json.string(m, "updated_at")), replied,
            Json.number(m, "file_count"), files(m));
    }

    static MemberInquiry inquiry(Map<String,Object> m, String expectedId) {
        MemberInquiry result = inquiry((Object) m);
        Results.protocol(result.id().equals(expectedId));
        return result;
    }

    static MemberInquiryPage page(Map<String,Object> m, MemberInquiryQuery query) {
        Results.protocol(m.get("items") instanceof List<?>);
        List<?> rows = (List<?>) m.get("items");
        int limit = query == null || query.limit() == null ? 30 : query.limit();
        Results.protocol(rows.size() <= Math.min(limit, 100));
        String cursor = null;
        if (m.containsKey("next_cursor")) {
            cursor = Json.string(m, "next_cursor");
            Results.protocol(cursor.matches("[a-zA-Z0-9_-]{1,2048}"));
        }
        List<MemberInquiry> items = new ArrayList<>(rows.size());
        for (Object row : rows) items.add(inquiry(row));
        return new MemberInquiryPage(items, cursor);
    }
}
