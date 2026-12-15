package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberKakaoBroadcastModels.*;

/**
 * Head 72's broadcast half: the estimate query (KBF06), the scheduled broadcast request
 * (KBF01), the broadcast read (KBF02), pause, resume and terminate (KBF03-KBF05), and the Kakao
 * send-group dispatch-now claim and cancellation (KBF07, KBF08).
 *
 * There is no method that requests an immediate broadcast, and {@link BroadcastRequest} cannot
 * express one: a broadcast is schedule-only, so an immediate send is not a call this client can
 * make.
 *
 * Two validations are ours and are applied before any request is issued: the start instant is
 * fourteen digits and the total is positive. Everything else about the instant is the vendor's.
 *
 * No route in this family declares an idempotency key, so none is sent and none is minted, and
 * no uncertain outcome is retried: read the broadcast back with {@link #kakaoBroadcast} instead.
 */
public final class MemberKakaoBroadcastApi {
    private static final int BODY_MAX = 65536;
    /** The prefix a broadcast's group id carries. */
    static final String GROUP_PREFIX = "BROADCAST-";
    private static final Set<String> BROADCAST_REQUIRED = Set.of("id", "workspace_id", "group_id",
        "template_id", "status", "start_instant");
    private static final Set<String> BROADCAST_FIELDS = Set.of("id", "workspace_id", "group_id",
        "template_id", "status", "start_instant", "vendor_broadcast_id", "expected_count",
        "sent_count", "current_count", "price_code", "charged_minor", "updated_at");
    private static final Set<String> GROUP_REQUIRED = Set.of("id", "workspace_id", "audience",
        "state");
    private static final Set<String> GROUP_FIELDS = Set.of("id", "workspace_id", "audience",
        "state", "member_id", "reservation_kind", "broadcast_id", "fallback_failure_count",
        "fallback_group_id");
    private final MemberRoutes routes;
    MemberKakaoBroadcastApi(MemberRoutes routes) { this.routes = routes; }

    private String broadcast(String broadcastId) {
        return routes.v1("/kakao/broadcasts/") + Inputs.segment(broadcastId);
    }
    private String group(String groupId) {
        return routes.v1("/kakao/send-groups/") + Inputs.segment(groupId);
    }
    // The two validations this client owns. A broadcast of nothing is not a broadcast.
    private static void scheduled(String profileId, String startInstant, long total) {
        MsgmcpException.require(profileId != null && !profileId.isEmpty());
        MsgmcpException.require(startInstant != null && startInstant.matches("[0-9]{14}"));
        MsgmcpException.require(total >= 1);
    }

    /** KBF06: the expected count and the estimated duration, both the vendor's to answer. */
    public BroadcastEstimate estimateKakaoBroadcast(BroadcastEstimateQuery query) {
        MsgmcpException.require(query != null);
        scheduled(query.profileId(), query.startInstant(), query.total());
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("profile_id", query.profileId());
        payload.put("start_instant", query.startInstant());
        payload.put("total", query.total());
        Map<String,Object> m = routes.accept(routes.v1("/kakao/broadcast-estimates"), "POST",
            Json.write(payload), null, BODY_MAX, 200).body();
        Results.protocol(m.keySet().containsAll(Set.of("expected_count", "estimated_duration_seconds")));
        return new BroadcastEstimate(Json.number(m, "expected_count"),
            Json.number(m, "estimated_duration_seconds"));
    }

    /**
     * KBF01: schedules one broadcast. It is pre-charged, so the answer carries the
     * reconciliation of that charge beside the stored broadcast.
     */
    public BroadcastOutcome requestKakaoBroadcast(BroadcastRequest request) {
        MsgmcpException.require(request != null && request.bubbleFormat() != null);
        scheduled(request.profileId(), request.startInstant(), request.total());
        MsgmcpException.require(request.templateId() != null && !request.templateId().isEmpty());
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("profile_id", request.profileId());
        payload.put("template_id", request.templateId());
        payload.put("bubble_format", request.bubbleFormat().name());
        payload.put("start_instant", request.startInstant());
        payload.put("total", request.total());
        Map<String,Object> m = routes.accept(routes.v1("/kakao/broadcasts"), "POST",
            Json.write(payload), null, BODY_MAX, 200).body();
        Results.protocol(m.keySet().containsAll(Set.of("broadcast", "refunded_minor", "refund_pending",
            "cloned")));
        Broadcast stored = projectBroadcast(Json.object(m.get("broadcast")));
        Results.protocol(m.get("refund_pending") instanceof Boolean
            && m.get("cloned") instanceof Boolean);
        long refunded = Json.number(m, "refunded_minor");
        boolean pending = (Boolean) m.get("refund_pending");
        return new BroadcastOutcome(stored, reconcile(refunded, pending, stored.status()),
            (Boolean) m.get("cloned"));
    }

    /** KBF02: the reader's view, carrying the prefixed group id and the derived total. */
    public BroadcastProjection kakaoBroadcast(String broadcastId) {
        Map<String,Object> m = routes.read(broadcast(broadcastId));
        Results.protocol(m.keySet().containsAll(Set.of("group_id", "status", "total")));
        String groupId = Json.string(m, "group_id");
        // The prefix is what tells a broadcast group from an ordinary one, so an unprefixed id
        // is a protocol failure rather than a group this client silently renames.
        Results.protocol(groupId.startsWith(GROUP_PREFIX));
        return new BroadcastProjection(groupId, groupState(Json.string(m, "status")),
            Json.number(m, "total"));
    }

    /** KBF03. Only a sending broadcast pauses; the vendor's answer is what is recorded. */
    public Broadcast pauseKakaoBroadcast(String broadcastId) {
        return act(broadcast(broadcastId) + "/pause");
    }

    /** KBF04. Only a paused broadcast resumes. */
    public Broadcast resumeKakaoBroadcast(String broadcastId) {
        return act(broadcast(broadcastId) + "/resume");
    }

    /** KBF05. Terminating is irreversible and refunds what was not sent. */
    public Broadcast terminateKakaoBroadcast(String broadcastId) {
        return act(broadcast(broadcastId) + "/termination");
    }

    /** KBF07: claims one Kakao send group for immediate dispatch and spends its deduction. */
    public SendGroup sendKakaoGroupNow(String groupId) {
        return projectGroup(routes.accept(group(groupId) + "/dispatch-now", "POST", null, null,
            BODY_MAX, 200).body(), groupId);
    }

    /** KBF08: cancels one Kakao send group; the refund owner is decided server-side. */
    public SendGroup cancelKakaoGroup(String groupId) {
        return projectGroup(routes.accept(group(groupId) + "/cancellation", "POST", null, null,
            BODY_MAX, 200).body(), groupId);
    }

    private Broadcast act(String url) {
        return projectBroadcast(routes.accept(url, "POST", null, null, BODY_MAX, 200).body());
    }

    // The four outcomes. A pending refund and a termination are unsettled, so neither can be
    // read as a completed send whatever was returned to the wallet.
    private static Reconciliation reconcile(long refunded, boolean pending,
            BroadcastStatus status) {
        if (status == BroadcastStatus.TERMINATED)
            return new Reconciliation(ReconciliationOutcome.TERMINATED_WITH_REFUND, false,
                refunded, pending);
        if (pending)
            return new Reconciliation(ReconciliationOutcome.REFUND_PENDING, false, refunded, true);
        if (refunded > 0)
            return new Reconciliation(ReconciliationOutcome.REFUNDED, true, refunded, false);
        return new Reconciliation(ReconciliationOutcome.SETTLED, true, 0, false);
    }

    private static SendGroupState groupState(String raw) {
        try {
            return SendGroupState.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
    }

    private static Long optionalCount(Map<String,Object> m, String key) {
        if (m.get(key) == null) return null;
        return Json.number(m, key);
    }

    private static String optional(Map<String,Object> m, String key) {
        if (m.get(key) == null) return null;
        Results.protocol(m.get(key) instanceof String s && !s.isEmpty());
        return (String) m.get(key);
    }

    private static Broadcast projectBroadcast(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(BROADCAST_REQUIRED));
        BroadcastStatus status;
        try {
            status = BroadcastStatus.valueOf(Json.string(m, "status"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        String instant = Json.string(m, "start_instant");
        Results.protocol(instant.matches("[0-9]{14}"));
        String id = Json.string(m, "id");
        String workspace = Json.string(m, "workspace_id");
        Results.protocol(MemberResults.identifier(id) && MemberResults.identifier(workspace));
        Long expected = optionalCount(m, "expected_count");
        Long sent = optionalCount(m, "sent_count");
        Long current = optionalCount(m, "current_count");
        long total = Math.max(expected == null ? 0 : expected,
            Math.max(sent == null ? 0 : sent, current == null ? 0 : current));
        return new Broadcast(id, workspace, Json.string(m, "group_id"),
            Json.string(m, "template_id"), optional(m, "vendor_broadcast_id"), status, instant,
            expected, sent, current, optional(m, "price_code"),
            optionalCount(m, "charged_minor"), optional(m, "updated_at"), total);
    }

    private static SendGroup projectGroup(Map<String,Object> m, String expectedId) {
        Results.protocol(m.keySet().containsAll(GROUP_REQUIRED));
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id) && id.equals(expectedId));
        SendGroupAudience audience;
        SendGroupKind kind = null;
        try {
            audience = SendGroupAudience.valueOf(Json.string(m, "audience"));
            if (m.get("reservation_kind") != null)
                kind = SendGroupKind.valueOf(Json.string(m, "reservation_kind"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        Long failures = optionalCount(m, "fallback_failure_count");
        Results.protocol(failures == null || failures >= 1);
        String workspace = Json.string(m, "workspace_id");
        Results.protocol(MemberResults.identifier(workspace));
        return new SendGroup(id, workspace, optional(m, "member_id"), audience, kind,
            groupState(Json.string(m, "state")), optional(m, "broadcast_id"), failures,
            optional(m, "fallback_group_id"));
    }
}
