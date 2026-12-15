package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberCrmModels.*;

/**
 * Head 108's member tags, contact tags and segments (CRM01-CRM13). VIEWER reaches no row;
 * deleting a tag or a segment is OWNER/ADMIN only.
 *
 * ONLY THE TWO CREATES DECLARE AN IDEMPOTENCY KEY, and both take the caller's own; no key is
 * minted here. Every other write names the version the caller read, so a stale write is refused
 * as 409 {@code crm_version_conflict}; the deletes state it as a query. A segment edited or
 * deleted since it was read is refused rather than overwritten.
 *
 * Declared refusals reach the caller as their own codes: 409 {@code crm_version_conflict},
 * {@code crm_duplicate}, {@code crm_limit_reached} and {@code idempotency_conflict}, 422
 * {@code crm_segment_invalid}, and 503 {@code crm_unavailable} while head 108 is off.
 */
public final class MemberCrmApi {
    private static final int BODY_BYTES = 8192;
    private final MemberRoutes routes;
    MemberCrmApi(MemberRoutes routes) { this.routes = routes; }

    private String path(String suffix) { return routes.v1("/crm" + suffix); }
    private static String id(String value, String pattern) {
        MsgmcpException.require(value != null && value.matches(pattern));
        return value;
    }
    private String contact(String contactId) {
        MsgmcpException.require(contactId != null && MemberResults.identifier(contactId));
        return path("/contacts/" + contactId + "/tags");
    }
    private static String version(long expectedVersion) {
        MsgmcpException.require(MemberCrmResults.version(expectedVersion));
        return "?expected_version=" + expectedVersion;
    }
    private Map<String,Object> send(String url, String method, Map<String,Object> body, String key, int status) {
        return routes.accept(url, method, Json.write(body), key, BODY_BYTES, status).body();
    }

    /** CRM01 */
    public List<CrmTag> listTags() {
        return MemberCrmResults.list(routes.read(path("/tags")), "tags", MemberCrmResults::tag);
    }
    /** CRM02. A tag name may carry personal data, so the server stores it sealed. */
    public CrmTag createTag(CrmTagInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null && MemberCrmResults.name(input.name()) && input.color() != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("name", input.name());
        body.put("color", input.color().wire());
        return MemberCrmResults.tag(send(path("/tags"), "POST", body, idempotencyKey, 201));
    }
    /** CRM03: at least one change at the version the caller read. */
    public CrmTag updateTag(String tagId, CrmTagPatch patch) {
        String url = path("/tags/" + id(tagId, MemberCrmResults.TAG_ID));
        MsgmcpException.require(patch != null && MemberCrmResults.version(patch.expectedVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.name() != null) body.put("name", requireName(patch.name()));
        if (patch.color() != null) body.put("color", patch.color().wire());
        MsgmcpException.require(body.size() >= 2);
        CrmTag tag = MemberCrmResults.tag(send(url, "PATCH", body, null, 200));
        Results.protocol(tag.id().equals(tagId));
        return tag;
    }
    /** CRM04 (OWNER/ADMIN). */
    public void deleteTag(String tagId, long expectedVersion) {
        routes.remove(path("/tags/" + id(tagId, MemberCrmResults.TAG_ID)) + version(expectedVersion), "DELETE", null, null);
    }
    /** CRM05 */
    public List<CrmTag> listContactTags(String contactId) {
        return MemberCrmResults.list(routes.read(contact(contactId)), "tags", MemberCrmResults::tag);
    }
    /** CRM06: a bodyless put; attaching an attached tag answers the same link again. */
    public CrmContactTag tagContact(String contactId, String tagId) {
        String url = contact(contactId) + "/" + id(tagId, MemberCrmResults.TAG_ID);
        return MemberCrmResults.contactTag(routes.accept(url, "PUT", null, null, 0, 200).body(), contactId, tagId);
    }
    /** CRM07 */
    public void untagContact(String contactId, String tagId) {
        routes.remove(contact(contactId) + "/" + id(tagId, MemberCrmResults.TAG_ID), "DELETE", null, null);
    }
    /** CRM08 */
    public List<CrmSegment> listSegments() {
        return MemberCrmResults.list(routes.read(path("/segments")), "segments", MemberCrmResults::segment);
    }
    /** CRM09 */
    public CrmSegment createSegment(CrmSegmentInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("name", requireName(input.name()));
        body.put("condition", requireCondition(input.condition()));
        return MemberCrmResults.segment(send(path("/segments"), "POST", body, idempotencyKey, 201));
    }
    /** CRM10 */
    public CrmSegment segment(String segmentId) {
        CrmSegment segment = MemberCrmResults.segment(routes.read(path("/segments/" + id(segmentId, MemberCrmResults.SEGMENT_ID))));
        Results.protocol(segment.id().equals(segmentId));
        return segment;
    }
    /** CRM11 */
    public CrmSegment updateSegment(String segmentId, CrmSegmentPatch patch) {
        String url = path("/segments/" + id(segmentId, MemberCrmResults.SEGMENT_ID));
        MsgmcpException.require(patch != null && MemberCrmResults.version(patch.expectedVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.name() != null) body.put("name", requireName(patch.name()));
        if (patch.condition() != null) body.put("condition", requireCondition(patch.condition()));
        MsgmcpException.require(body.size() >= 2);
        return MemberCrmResults.segment(send(url, "PATCH", body, null, 200));
    }
    /** CRM12 (OWNER/ADMIN). */
    public void deleteSegment(String segmentId, long expectedVersion) {
        routes.remove(path("/segments/" + id(segmentId, MemberCrmResults.SEGMENT_ID)) + version(expectedVersion),
            "DELETE", null, null);
    }
    /** CRM13. The count stops at 5000 and records nothing. */
    public CrmSegmentCount countSegment(Map<String,Object> condition) {
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("condition", requireCondition(condition));
        return MemberCrmResults.count(send(path("/segments:count"), "POST", body, null, 200));
    }

    private static String requireName(String value) {
        MsgmcpException.require(MemberCrmResults.name(value));
        return value;
    }
    /** A condition holding a value JSON cannot write is a caller error, not a protocol one. */
    private static Map<String,Object> requireCondition(Map<String,Object> value) {
        boolean ok;
        try { ok = MemberCrmResults.condition(value); } catch (MsgmcpException error) { ok = false; }
        MsgmcpException.require(ok);
        return value;
    }
}
