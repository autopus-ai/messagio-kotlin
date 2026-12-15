package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberInboxModels.*;

/**
 * The account-owned notice inbox (INB01-INB06). The family is account-scoped, so it is served
 * under /v1/account with no workspace segment. None of these routes declares Idempotency-Key, so
 * none is accepted or sent; the archive route declares 204 and projects nothing.
 */
public final class MemberInboxApi {
    private final MemberRoutes routes;
    MemberInboxApi(MemberRoutes routes) { this.routes = routes; }

    private String inbox(String suffix) { return routes.account("/inbox" + suffix); }
    private String notice(String notificationId, String suffix) {
        MsgmcpException.require(notificationId != null && notificationId.matches(MemberInboxResults.ID));
        return inbox("/" + Inputs.segment(notificationId) + suffix);
    }
    private static String noticeId(String value, boolean cutoff) {
        MsgmcpException.require(value != null && (value.matches(MemberInboxResults.ID)
            || cutoff && value.matches("inb49_[A-Za-z0-9_-]{1,1018}")));
        return value;
    }

    /** INB01: one bounded page. A limit or cursor the caller did not supply is never sent. */
    public NoticePage listNotices(NoticeQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null && query.limit() != null) {
            MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
            values.put("limit", query.limit().toString());
        }
        if (query != null && query.cursor() != null) values.put("cursor", noticeId(query.cursor(), false));
        return MemberInboxResults.page(routes.read(inbox("") + Inputs.query(values)), query);
    }

    /** INB02: one notice, projected as the shape its kind declares. */
    public Notice notice(String notificationId) {
        return MemberInboxResults.single(routes.read(notice(notificationId, "")));
    }

    /** INB03: marks one notice read. The declared body is the empty object. */
    public Notice markNoticeRead(String notificationId) {
        return MemberInboxResults.single(
            routes.mutate(notice(notificationId, "/read"), "POST", "{}", null, 200));
    }

    /** INB04: the bounded bulk first-read, anchored on the caller's own cutoff token. */
    public ReadAllResult markAllNoticesRead(ReadAllInput input) {
        MsgmcpException.require(input != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("cutoff_notification_id", noticeId(input.cutoffNotificationId(), true));
        if (input.beforeNotificationId() != null) {
            body.put("before_notification_id", noticeId(input.beforeNotificationId(), false));
        }
        return MemberInboxResults.readAll(
            routes.mutate(inbox("/read-all"), "POST", Json.write(body), null, 200));
    }

    /** INB05: the recorded cutoff, or none when the route answers the declared null. */
    public NoticeCutoff noticeCutoff() {
        return MemberInboxResults.cutoff(routes.read(inbox("/read-all")));
    }

    /** INB06: the declared 204 archive. There is nothing to project. */
    public void archiveNotice(String notificationId) {
        routes.remove(notice(notificationId, "/archive"), "POST", "{}", null);
    }
}
