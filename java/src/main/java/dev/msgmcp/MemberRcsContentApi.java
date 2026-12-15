package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberRcsContentModels.*;

/**
 * Head 81's member surface: one agency's auto-replies (RCC01-RCC03), one brand's news feed
 * with its publication and retirement (RCC06-RCC10) and the release of an attachment pin
 * (RCC05 DELETE).
 *
 * Two rows of that head are absent and neither is faked. The attachment intake (RCC04) carries
 * the picture itself as the request body under its own binary content type, and the byte read
 * (RCC05 GET) answers those bytes back. This client speaks JSON only, so it can neither post
 * nor read them. What it can do it does: bytes already stored are named by the reference an
 * auto-reply or a news entry carries, and that reference is what binds a slot here, so reusing
 * stored bytes never needs the intake.
 *
 * Nothing here removes anything. A deleted auto-reply and a retired entry stay readable and
 * terminal; deleting an auto-reply a live chatbot configuration still names is refused with
 * content_in_use, and writing to a retired entry with content_conflict.
 *
 * No route of this family declares an idempotency key, so none is sent; read the collection
 * back rather than writing again.
 */
public final class MemberRcsContentApi {
    /** The declared request bound of every bodied JSON route of head 81. */
    private static final int REQUEST_BYTES = 65536;
    private final MemberRoutes routes;
    MemberRcsContentApi(MemberRoutes routes) { this.routes = routes; }

    /** RCC01 GET. The limit is required: the route refuses a listing that states none. */
    public AutoReplyPage listAutoReplies(String connectionId, String agencyId, ContentPageQuery query) {
        String url = autoReplies(connectionId, agencyId) + page(query, false);
        return MemberRcsContentResults.autoReplies(routes.read(url), agencyId);
    }

    /** RCC01 POST. The keyword is unique among the agency's active auto-replies. */
    public AutoReply createAutoReply(String connectionId, String agencyId, AutoReplyForm form) {
        String url = autoReplies(connectionId, agencyId);
        return MemberRcsContentResults.autoReply(write(url, "POST", replyBody(form)), agencyId);
    }

    /** RCC02 GET. A deleted auto-reply is still readable, with its terminal status. */
    public AutoReply autoReply(String connectionId, String agencyId, String autoReplyId) {
        return MemberRcsContentResults.autoReply(
            routes.read(autoReplyPath(connectionId, agencyId, autoReplyId)), agencyId);
    }

    /** RCC02 PUT. The whole form is replaced; a deleted auto-reply cannot be edited. */
    public AutoReply updateAutoReply(String connectionId, String agencyId, String autoReplyId,
            AutoReplyForm form) {
        String url = autoReplyPath(connectionId, agencyId, autoReplyId);
        return MemberRcsContentResults.autoReply(write(url, "PUT", replyBody(form)), agencyId);
    }

    /** RCC02 DELETE. Terminal: the row stays readable as DELETED and there is no restore. */
    public AutoReplyDeletion deleteAutoReply(String connectionId, String agencyId, String autoReplyId) {
        String url = autoReplyPath(connectionId, agencyId, autoReplyId);
        return MemberRcsContentResults.deletion(
            routes.mutate(url, "DELETE", null, null, 200), autoReplyId);
    }

    /**
     * RCC03. Pins stored bytes to one slot of one auto-reply. The reference is one read from
     * an attachment; binding a slot that already holds one mints a new pin and releases the
     * old, which stays the only path to the old bytes.
     */
    public ContentAttachment bindAutoReplyAttachment(String connectionId, String agencyId,
            String autoReplyId, int slot, AssetRef asset) {
        String url = autoReplyPath(connectionId, agencyId, autoReplyId) + "/attachments/" + slot(slot);
        return MemberRcsContentResults.attachment(write(url, "PUT", bindingBody(asset)));
    }

    /** RCC06 GET. A live query narrows the page to the entries that are not retired. */
    public FeedPage listNews(String connectionId, String brandId, ContentPageQuery query) {
        String url = news(connectionId, brandId, "") + page(query, true);
        return MemberRcsContentResults.feedEntries(routes.read(url), brandId);
    }

    /** RCC06 POST. A new entry is a DRAFT: it is exposed to nobody until it is published. */
    public FeedEntry createNewsEntry(String connectionId, String brandId, FeedForm form) {
        String url = news(connectionId, brandId, "");
        return MemberRcsContentResults.feedEntry(write(url, "POST", feedBody(form)), brandId);
    }

    /** RCC07 GET. A retired entry is still readable, with its terminal exposure. */
    public FeedEntry newsEntry(String connectionId, String brandId, String feedId) {
        String url = news(connectionId, brandId, "/" + Inputs.segment(feedId));
        return MemberRcsContentResults.feedEntry(routes.read(url), brandId);
    }

    /** RCC07 PUT. Editing a retired entry is refused with content_conflict. */
    public FeedEntry updateNewsEntry(String connectionId, String brandId, String feedId, FeedForm form) {
        String url = news(connectionId, brandId, "/" + Inputs.segment(feedId));
        return MemberRcsContentResults.feedEntry(write(url, "PUT", feedBody(form)), brandId);
    }

    /** RCC08. Publishes a draft. Only a draft can be published. */
    public FeedEntry publishNewsEntry(String connectionId, String brandId, String feedId) {
        return transition(connectionId, brandId, feedId, "/publish");
    }

    /** RCC09. Retires a published entry. Terminal and one-way. */
    public FeedEntry retireNewsEntry(String connectionId, String brandId, String feedId) {
        return transition(connectionId, brandId, feedId, "/retire");
    }

    /** RCC10. The same immutable pin, over one slot of one news entry. */
    public ContentAttachment bindNewsAttachment(String connectionId, String brandId, String feedId,
            int slot, AssetRef asset) {
        String url = news(connectionId, brandId, "/" + Inputs.segment(feedId))
            + "/attachments/" + slot(slot);
        return MemberRcsContentResults.attachment(write(url, "PUT", bindingBody(asset)));
    }

    /**
     * RCC05 DELETE. Releases one pin. The bytes are not deleted: the released pin remains the
     * only path to them, which is why this answers the pin rather than the bytes.
     */
    public AttachmentRelease releaseAttachment(String connectionId, String attachmentId) {
        String url = routes.v1("/rcs/connections/" + Inputs.segment(connectionId)
            + "/content-attachments/" + Inputs.segment(attachmentId));
        return MemberRcsContentResults.release(
            routes.mutate(url, "DELETE", null, null, 200), attachmentId);
    }

    // Both exposure transitions carry no body at all: the act is the route.
    private FeedEntry transition(String connectionId, String brandId, String feedId, String suffix) {
        String url = news(connectionId, brandId, "/" + Inputs.segment(feedId) + suffix);
        return MemberRcsContentResults.feedEntry(
            routes.mutate(url, "POST", null, null, 200), brandId);
    }

    private Map<String,Object> write(String url, String method, String body) {
        return routes.accept(url, method, body, null, REQUEST_BYTES, 200).body();
    }

    private static String replyBody(AutoReplyForm form) {
        MsgmcpException.require(form != null);
        Inputs.bytes(form.name(), 64, true);
        Inputs.bytes(form.keyword(), 64, true);
        Inputs.bytes(form.replyText(), 1000, true);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("name", form.name());
        body.put("keyword", form.keyword());
        body.put("reply_text", form.replyText());
        return Json.write(body);
    }

    private static String feedBody(FeedForm form) {
        MsgmcpException.require(form != null);
        Inputs.bytes(form.title(), 100, true);
        Inputs.bytes(form.body(), 2000, true);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("title", form.title());
        body.put("body", form.body());
        return Json.write(body);
    }

    // The binding names an asset reference and nothing else, so it cannot carry bytes or a
    // digest of its own. The reference can only be one this client read.
    private static String bindingBody(AssetRef asset) {
        MsgmcpException.require(asset != null);
        return Json.write(Map.of("asset_id", asset.value()));
    }

    private static String slot(int slot) {
        MsgmcpException.require(slot >= 1 && slot <= 8);
        return Integer.toString(slot);
    }

    // The limit is required by both listings and is never defaulted here. `live` belongs to the
    // news listing alone, so stating it on the auto-reply listing is refused rather than dropped.
    private static String page(ContentPageQuery query, boolean feed) {
        MsgmcpException.require(query != null);
        MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
        Map<String,String> values = new LinkedHashMap<>();
        if (query.offset() != null) {
            MsgmcpException.require(query.offset() >= 0);
            values.put("offset", Integer.toString(query.offset()));
        }
        values.put("limit", Integer.toString(query.limit()));
        if (query.live() != null) {
            MsgmcpException.require(feed);
            values.put("live", query.live() ? "true" : "false");
        }
        return Inputs.query(values);
    }

    private String autoReplies(String connectionId, String agencyId) {
        return routes.v1("/rcs/connections/" + Inputs.segment(connectionId) + "/agencies/"
            + Inputs.segment(agencyId) + "/auto-replies");
    }

    private String autoReplyPath(String connectionId, String agencyId, String autoReplyId) {
        return autoReplies(connectionId, agencyId) + "/" + Inputs.segment(autoReplyId);
    }

    private String news(String connectionId, String brandId, String suffix) {
        MsgmcpException.require(brandId != null && brandId.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,12}"));
        return routes.v1("/rcs/connections/" + Inputs.segment(connectionId) + "/brands/"
            + Inputs.segment(brandId) + "/news" + suffix);
    }
}
