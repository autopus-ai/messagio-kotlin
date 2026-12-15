package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberSupportModels.*;
import static dev.msgmcp.Models.SupportHistoryPage;
import static dev.msgmcp.Models.SupportHistoryQuery;

/**
 * The member support inquiry family (SUP01-SUP03, SUP08-SUP10). The family is served on the
 * console surface under /api/v1. No route here declares Idempotency-Key, so none is accepted or
 * sent; the mutations carry the caller's own expected version instead. The operator claim and
 * reply routes are out of this client entirely.
 */
public final class MemberSupportApi {
    private final MemberRoutes routes;
    MemberSupportApi(MemberRoutes routes) { this.routes = routes; }

    private String support(String suffix) { return routes.api("/support" + suffix); }
    private String path(String supportId) {
        MsgmcpException.require(supportId != null && MemberResults.identifier(supportId));
        return support("/" + Inputs.segment(supportId));
    }
    /** The inquiry text is bounded in code points, must be non-blank and must carry no NUL. */
    private static String text(String value) {
        MsgmcpException.require(value != null && value.indexOf(0) < 0
            && value.codePointCount(0, value.length()) >= 1
            && value.codePointCount(0, value.length()) <= 10000 && !value.isBlank());
        return value;
    }

    /** SUP01: one bounded page of the member's own live inquiries. */
    public MemberInquiryPage listInquiries(MemberInquiryQuery query) {
        Map<String,String> values = MemberResults.pageValues(query == null ? null : query.limit(),
            query == null ? null : query.cursor(), "cursor", true);
        if (query != null && query.status() != null) {
            MsgmcpException.require(MemberSupportResults.STATES.contains(query.status()));
            values.put("status", query.status());
        }
        return MemberSupportResults.page(routes.read(support("") + Inputs.query(values)), query);
    }

    /**
     * SUP11: asks for one indirect upload target. The answer is exactly a content-addressed
     * object key, an https upload URL and the instant that URL stops working; no object is read
     * or written here. The URL is a credential: it is handed to the caller and is never logged,
     * stored or cached by this client, and it must not be used after {@code expiresAt} - ask for
     * a new target instead. Upload the bytes to it, then pass the object key to
     * {@link #createInquiry(String, java.util.List)}.
     */
    public UploadTarget createUploadTarget(UploadRequest request) {
        MsgmcpException.require(request != null && request.digest() != null
            && request.digest().matches("[0-9a-f]{64}")
            && MemberSupportResults.CONTENT_TYPES.contains(request.contentType())
            && request.byteSize() >= 1
            && request.byteSize() <= MemberSupportResults.FILE_BYTES_LIMIT);
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("digest", request.digest());
        payload.put("content_type", request.contentType());
        payload.put("byte_size", request.byteSize());
        return MemberSupportResults.uploadTarget(
            routes.mutate(support("/uploads"), "POST", Json.write(payload), null, 200));
    }

    /** SUP02: opens one inquiry. The route declares no idempotency header, so none is sent. */
    public MemberInquiry createInquiry(String body) {
        return createInquiry(body, null);
    }

    /**
     * SUP02 carrying attachment keys an upload target already issued. At most five entries, each
     * at most 10 MiB and one of the three declared content types. An absent list stays absent
     * from the request body: no empty array is invented for the server.
     */
    public MemberInquiry createInquiry(String body, List<AttachmentInput> attachments) {
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("body", text(body));
        if (attachments != null) {
            payload.put("attachments", attachmentInputs(attachments));
        }
        return MemberSupportResults.inquiry((Object) routes.mutate(support(""), "POST",
            Json.write(payload), null, 200));
    }

    private static List<Object> attachmentInputs(List<AttachmentInput> attachments) {
        MsgmcpException.require(attachments.size() <= MemberSupportResults.FILE_LIMIT);
        Set<String> keys = new LinkedHashSet<>();
        List<Object> rows = new ArrayList<>(attachments.size());
        for (AttachmentInput input : attachments) {
            MsgmcpException.require(input != null && input.objectKey() != null
                && input.objectKey().matches("[!-~]{1,255}")
                && MemberSupportResults.CONTENT_TYPES.contains(input.contentType())
                && input.byteSize() >= 1
                && input.byteSize() <= MemberSupportResults.FILE_BYTES_LIMIT);
            // The same object submitted twice would ask the server to attach one file as two.
            MsgmcpException.require(keys.add(input.objectKey()));
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("object_key", input.objectKey());
            row.put("content_type", input.contentType());
            row.put("byte_size", input.byteSize());
            rows.add(row);
        }
        return rows;
    }

    /** SUP03: one of the member's own inquiries. */
    public MemberInquiry inquiry(String supportId) {
        return MemberSupportResults.inquiry(routes.read(path(supportId)), supportId);
    }

    /** SUP08: edits the inquiry text at the caller's expected version. */
    public MemberInquiry updateInquiry(String supportId, String body, long expectedVersion) {
        String url = path(supportId);
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("body", text(body));
        payload.put("expected_version", version(expectedVersion));
        return MemberSupportResults.inquiry(
            routes.mutate(url, "PATCH", Json.write(payload), null, 200), supportId);
    }

    /**
     * SUP09: the member's own logical archive. The route declares 204 and preserves the evidence,
     * so nothing is projected and no body is expected back.
     */
    public void deleteInquiry(String supportId, long expectedVersion) {
        routes.remove(path(supportId), "DELETE",
            MemberResults.expectedVersionBody(expectedVersion), null);
    }

    /** SUP10: the retention read, which is the only projection carrying a retention state. */
    public SupportHistoryPage listSupportHistory(SupportHistoryQuery query) {
        Map<String,String> values = MemberResults.pageValues(query == null ? null : query.limit(),
            query == null ? null : query.cursor(), "cursor", true);
        return MemberResults.history(routes.read(support("/history") + Inputs.query(values)), query);
    }

    private static long version(long value) {
        MsgmcpException.require(value >= 1 && value <= 9007199254740991L);
        return value;
    }
}
