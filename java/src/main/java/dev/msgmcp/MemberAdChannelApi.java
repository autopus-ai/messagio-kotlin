package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberAdChannelModels.*;

/**
 * Head 84's member surface - the advertising channel application (KAC01), its submission
 * (KAC02) and the per-audience eligibility (KAC05) - together with head 87's single member row,
 * the read of the 080 unsubscribe number this workspace holds (BCA01).
 *
 * NOTHING HERE SENDS AND NOTHING HERE UPLOADS. The submission names evidence identifiers the
 * private sender-evidence route already produced, so there is no upload method and no
 * presigned-URL method: the family that scans, sanitises and encrypts those documents already
 * owns that route. The eligibility read gates no send path, because this product authors no
 * Kakao send group at all.
 *
 * NO POLICY VALUE IS EVER SUPPLIED HERE. When the deployment has stated no friend-count floor,
 * recency window, required document count, retention period or approval intake, the read names
 * exactly those gaps and the submission is refused with its own code. This client reports the
 * refusal; it defaults nothing.
 *
 * THE 080 MUTATIONS ARE ABSENT BECAUSE THEY ARE OPERATOR ROWS. A claim allocates a number a
 * carrier owns and somebody pays for per number and per minute, and who pays is an undecided
 * user decision, so the claim, the release, the PIN rotation and the custom numbers are all
 * operator-audience. No route reads a PIN, and {@link HeldBlockCallNumber} has no field for one.
 */
public final class MemberAdChannelApi {
    /** The declared request bound of the submission. */
    private static final int SUBMIT_BYTES = 2048;
    private final MemberRoutes routes;
    MemberAdChannelApi(MemberRoutes routes) { this.routes = routes; }

    private String adChannel(String profileId) {
        return routes.v1("/kakao-profiles/" + Inputs.segment(profileId) + "/ad-channel");
    }

    /**
     * KAC01. The state, the flag derived from approval, the attached documents and the policy
     * values this deployment has not stated yet.
     */
    public AdChannelApplication adChannelApplication(String profileId) {
        return MemberAdChannelResults.application(routes.read(adChannel(profileId)));
    }

    /**
     * KAC02. Recorded PENDING and committed before the vendor edge is touched; a vendor
     * refusal rolls it back to NOT_REQUESTED, so a 502 here means the member has not applied.
     * The friend count is the member's own declaration and is sent as stated.
     */
    public AdChannelApplication submitAdChannelApplication(String profileId,
            AdChannelSubmission submission) {
        MsgmcpException.require(submission != null);
        MsgmcpException.require(submission.declaredFriendCount() >= 0);
        MsgmcpException.require(submission.declaredLastSendAt() != null);
        MsgmcpException.require(!submission.evidenceIds().isEmpty()
            && submission.evidenceIds().size() <= 16);
        for (String id : submission.evidenceIds())
            MsgmcpException.require(id != null && id.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}"));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("declared_friend_count", submission.declaredFriendCount());
        body.put("declared_last_send_at", Inputs.time(submission.declaredLastSendAt()));
        body.put("evidence_ids", submission.evidenceIds());
        return MemberAdChannelResults.application(routes.accept(
            adChannel(profileId) + "/applications", "POST", Json.write(body), null,
            SUBMIT_BYTES, 201).body());
    }

    /**
     * KAC05. The audience is the caller's to state: the answer differs per audience, so none is
     * defaulted. An eligible answer carries the unsubscribe number that justified it.
     */
    public AdChannelEligibility adChannelEligibility(String profileId,
            AdChannelAudience audience) {
        MsgmcpException.require(audience != null);
        String url = adChannel(profileId) + "/eligibility"
            + Inputs.query(Map.of("audience", audience.name()));
        return MemberAdChannelResults.eligibility(routes.read(url));
    }

    /**
     * BCA01. The 080 number this workspace holds, with its state and its source. A workspace
     * that holds none is refused by the route rather than answered with an empty number.
     */
    public HeldBlockCallNumber heldBlockCallNumber() {
        return MemberAdChannelResults.held(routes.read(routes.v1("/block-call-assignment")));
    }
}
