package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberKakaoProfileModels.*;
import static dev.msgmcp.Models.KakaoGroupAssignment;
import static dev.msgmcp.Models.KakaoGroupAssignmentPage;
import static dev.msgmcp.Models.KakaoGroupAssignmentQuery;

/**
 * The member Kakao profile family: the two-step registration handshake (KKP01/KKP02), the profile
 * reads (KKP03/KKP04) and the contact-group assignments of a profile (KKP05-KKP07). The two
 * registration routes declare Idempotency-Key, so the caller's own key is required there and no
 * key is minted; the reads declare none and send none.
 */
public final class MemberKakaoProfileApi {
    private static final long MAX_VERSION = 9007199254740991L;
    private final MemberRoutes routes;
    MemberKakaoProfileApi(MemberRoutes routes) { this.routes = routes; }

    private String profiles(String suffix) { return routes.v1("/kakao/profiles" + suffix); }
    private String profile(String profileId) { return profiles("/" + Inputs.segment(profileId)); }
    private String assignments(String profileId) { return profile(profileId) + "/group-assignments"; }

    /** KKP01: opens a verification challenge. The route declares the key header, so it is required. */
    public KakaoProfileResult createKakaoProfileChallenge(KakaoChallengeInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null && input.channelId() != null
            && input.channelId().matches("[!-~]{1,128}")
            && input.phone() != null && input.phone().matches("010[0-9]{8}")
            && input.categoryCode() != null && input.categoryCode().matches("[0-9]{1,32}"));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("channel_id", input.channelId());
        body.put("phone", input.phone());
        body.put("category_code", input.categoryCode());
        return MemberKakaoProfileResults.result(routes.accept(routes.v1("/kakao/profile-challenges"), "POST",
            Json.write(body), idempotencyKey, 4096, 200).body());
    }

    /** KKP02: redeems the challenge token. The route declares the key header, so it is required. */
    public KakaoProfileResult registerKakaoProfile(KakaoRegisterInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null && input.challengeId() != null
            && input.challengeId().matches("[A-Za-z0-9][A-Za-z0-9_-]{0,127}")
            && input.token() != null && input.token().matches("[!-~]{1,128}"));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("challenge_id", input.challengeId());
        body.put("token", input.token());
        return MemberKakaoProfileResults.result(routes.accept(profiles(""), "POST",
            Json.write(body), idempotencyKey, 4096, 200).body());
    }

    /** KKP03: one bounded page of registered profiles. */
    public KakaoProfilePage listKakaoProfiles(KakaoProfileQuery query) {
        Map<String,String> values = MemberResults.pageValues(query == null ? null : query.limit(),
            query == null ? null : query.afterId(), "after_id", false);
        return MemberKakaoProfileResults.page(routes.read(profiles("") + Inputs.query(values)), query);
    }

    /** KKP04: one registered profile. */
    public KakaoProfile kakaoProfile(String profileId) {
        return MemberKakaoProfileResults.profile(routes.read(profile(profileId)), profileId);
    }

    /** KKP05: binds one contact group to a profile under the caller's own key. */
    public KakaoGroupAssignment assignKakaoProfileGroup(String profileId, String groupId, String idempotencyKey) {
        MsgmcpException.require(groupId != null && MemberResults.identifier(groupId));
        Inputs.visible(idempotencyKey, 128);
        return MemberResults.assignment(
            routes.mutate(assignments(profileId), "POST", Json.write(Map.of("group_id", groupId)),
                idempotencyKey, 200), profileId, groupId);
    }

    /** KKP06: releases one binding at the caller's expected version. */
    public KakaoGroupAssignment releaseKakaoProfileGroup(String profileId, String groupId, long version, String idempotencyKey) {
        MsgmcpException.require(version >= 1 && version <= MAX_VERSION);
        Inputs.visible(idempotencyKey, 128);
        String url = assignments(profileId) + "/" + Inputs.segment(groupId) + "/release";
        return MemberResults.assignment(
            routes.mutate(url, "POST", Json.write(Map.of("version", version)), idempotencyKey, 200),
            profileId, groupId);
    }

    /** KKP07: one bounded page of the bindings of a profile. */
    public KakaoGroupAssignmentPage listKakaoProfileGroupAssignments(String profileId, KakaoGroupAssignmentQuery query) {
        Map<String,String> values = MemberResults.pageValues(query == null ? null : query.limit(),
            query == null ? null : query.afterGroupId(), "after_group_id", false);
        return MemberResults.assignments(
            routes.read(assignments(profileId) + Inputs.query(values)), profileId, query);
    }
}
