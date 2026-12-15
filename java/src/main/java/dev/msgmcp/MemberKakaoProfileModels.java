package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public value types for the member Kakao profile family (KKP01-KKP07). The registration result
 * reports the route's own status and replay flag verbatim: neither is ever inferred from the other.
 */
public final class MemberKakaoProfileModels {
    private MemberKakaoProfileModels() {}

    /** KKP01 body: the channel, the verification phone and the declared category code. */
    public record KakaoChallengeInput(String channelId, String phone, String categoryCode) {
        @Override public String toString() { return "KakaoChallengeInput[redacted]"; }
    }

    /** KKP02 body: the challenge the provider issued and the token the member received. */
    public record KakaoRegisterInput(String challengeId, String token) {
        @Override public String toString() { return "KakaoRegisterInput[redacted]"; }
    }

    /** The pending verification challenge, present only while one is outstanding. */
    public record KakaoChallenge(String id, Instant expiresAt) {}

    /** One registered sending profile. */
    public record KakaoProfile(String id, String channelId, String state, Instant createdAt) {}

    /** KKP01 and KKP02 answer: the status as returned, plus whichever arm it carries. */
    public record KakaoProfileResult(String status, boolean replayed, KakaoChallenge challenge,
        KakaoProfile profile) {}

    /** KKP03: `nextAfterId` is the declared empty string when there is no further page. */
    public record KakaoProfilePage(List<KakaoProfile> profiles, String nextAfterId) {
        public KakaoProfilePage { profiles = List.copyOf(profiles); }
    }

    /** KKP03 query. Both members are optional and are omitted from the URL when absent. */
    public record KakaoProfileQuery(Integer limit, String afterId) {}
}
