package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberAdChannelModels.*;

/**
 * Projections for heads 84 and 87. A member this client does not declare is ignored and never projected (forward compatibility).
 * An answer whose derived advertising flag disagrees with the state it was derived from: a body
 * that claimed APPROVED with the flag off is a protocol failure: it would leave a caller choosing
 * which half to believe.
 *
 * The 080 read is projected by the provider's own declared number shape, and a PIN or a PIN
 * version arriving there is an undeclared field - dropped, never forwarded.
 */
final class MemberAdChannelResults {
    private MemberAdChannelResults() {}
    private static final Set<String> APPLICATION_REQUIRED = Set.of("workspace_id", "profile_id",
        "state", "advertising_enabled", "version", "documents", "policy_gaps");
    private static final Set<String> APPLICATION_FIELDS = Set.of("workspace_id", "profile_id",
        "state", "advertising_enabled", "version", "documents", "policy_gaps",
        "declared_friend_count", "declared_last_send_at", "submitted_at", "decided_at",
        "decided_by", "decision_reason");
    private static final Set<String> DOCUMENT_FIELDS = Set.of("evidence_id", "kind",
        "attached_at");
    private static final Set<String> HELD_FIELDS = Set.of("number", "state", "source");

    private static Instant optionalInstant(Map<String,Object> m, String key) {
        return m.containsKey(key) ? Results.instant(Json.string(m, key)) : null;
    }

    private static AdChannelDocument document(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(DOCUMENT_FIELDS));
        String id = Json.string(m, "evidence_id");
        Results.protocol(id.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}")
            && Json.string(m, "kind").equals("KAKAO_AD_CHANNEL_APPLICATION_DOC"));
        return new AdChannelDocument(id, AdChannelDocumentKind.KAKAO_AD_CHANNEL_APPLICATION_DOC,
            Results.instant(Json.string(m, "attached_at")));
    }

    static AdChannelApplication application(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(APPLICATION_REQUIRED)
            && m.get("advertising_enabled") instanceof Boolean
            && m.get("documents") instanceof List<?> && m.get("policy_gaps") instanceof List<?>);
        String workspace = Json.string(m, "workspace_id"), profile = Json.string(m, "profile_id");
        long version = Json.number(m, "version");
        Results.protocol(MemberResults.identifier(workspace) && MemberResults.identifier(profile)
            && version >= 1);
        AdChannelState state;
        try { state = AdChannelState.valueOf(Json.string(m, "state")); }
        catch (IllegalArgumentException error) { throw MsgmcpException.protocol(); }
        // The flag is derived from approval on the server; an answer where the two disagree is
        // refused rather than narrowed to whichever field the caller happens to read.
        Results.protocol((Boolean)m.get("advertising_enabled")
            == (state == AdChannelState.APPROVED));
        List<AdChannelDocument> documents = new ArrayList<>();
        for (Object row : (List<?>)m.get("documents")) documents.add(document(row));
        List<AdChannelPolicyGap> gaps = new ArrayList<>();
        for (Object row : (List<?>)m.get("policy_gaps")) {
            Results.protocol(row instanceof String);
            gaps.add(AdChannelPolicyGap.of((String)row));
        }
        Long friends = null;
        if (m.containsKey("declared_friend_count")) {
            friends = Json.number(m, "declared_friend_count");
            Results.protocol(friends >= 0);
        }
        String reason = m.containsKey("decision_reason") ? Json.string(m, "decision_reason") : null;
        Results.protocol(reason == null || reason.length() <= 200);
        String decidedBy = m.containsKey("decided_by") ? Json.string(m, "decided_by") : null;
        AdChannelApplicationDetail detail = new AdChannelApplicationDetail(workspace, profile,
            version, documents, gaps, friends,
            optionalInstant(m, "declared_last_send_at"), optionalInstant(m, "submitted_at"),
            optionalInstant(m, "decided_at"), decidedBy, reason);
        return switch (state) {
            case UNAVAILABLE -> new AdChannelUnavailable(detail);
            case NOT_REQUESTED -> new AdChannelNotRequested(detail);
            case PENDING -> new AdChannelPending(detail);
            case APPROVED -> new AdChannelApproved(detail);
            case REJECTED -> new AdChannelRejected(detail);
        };
    }

    static AdChannelEligibility eligibility(Map<String,Object> m) {
        Results.protocol(m.get("eligible") instanceof Boolean);
        String reason = Json.string(m, "reason");
        if ((Boolean)m.get("eligible")) {
            // The permission is never held without the number that justified it.
            Results.protocol(reason.isEmpty() && m.containsKey("unsubscribe_number"));
            String number = Json.string(m, "unsubscribe_number");
            Results.protocol(!number.isEmpty() && number.length() <= 32);
            return new AdChannelEligible(number);
        }
        Results.protocol(!m.containsKey("unsubscribe_number"));
        return new AdChannelIneligible(AdChannelIneligibility.of(reason));
    }

    static HeldBlockCallNumber held(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(HELD_FIELDS));
        String number = Json.string(m, "number");
        Results.protocol(number.matches("080[0-9]{5,10}"));
        try {
            return new HeldBlockCallNumber(number, BlockCallState.valueOf(Json.string(m, "state")),
                BlockCallSource.valueOf(Json.string(m, "source")));
        } catch (IllegalArgumentException error) {
            throw MsgmcpException.protocol();
        }
    }
}
