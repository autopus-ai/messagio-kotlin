package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberKakaoProfileModels.*;

/** Projections for the member Kakao profile routes; an undeclared member is ignored. */
final class MemberKakaoProfileResults {
    private MemberKakaoProfileResults() {}

    private static final Set<String> STATUSES = Set.of("UNKNOWN", "SUCCEEDED", "REJECTED");
    private static final Set<String> STATES = Set.of("REGISTERED", "SYNTHETIC_REGISTERED");
    private static final String ID = "[A-Za-z0-9][A-Za-z0-9_-]{0,127}";

    private static void closed(Map<String,Object> m, Set<String> required, Set<String> optional) {
        Results.protocol(m.keySet().containsAll(required));
    }

    static KakaoProfile profile(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("id", "channel_id", "state", "created_at"), Set.of());
        String state = Json.string(m, "state");
        Results.protocol(Json.string(m, "id").matches(ID) && STATES.contains(state)
            && Json.string(m, "channel_id").matches("[!-~]{1,128}"));
        return new KakaoProfile(Json.string(m, "id"), Json.string(m, "channel_id"), state,
            Results.instant(Json.string(m, "created_at")));
    }

    static KakaoProfile profile(Map<String,Object> m, String expectedId) {
        KakaoProfile result = profile((Object) m);
        Results.protocol(result.id().equals(expectedId));
        return result;
    }

    private static KakaoChallenge challenge(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("id", "expires_at"), Set.of());
        Results.protocol(Json.string(m, "id").matches(ID));
        return new KakaoChallenge(Json.string(m, "id"), Results.instant(Json.string(m, "expires_at")));
    }

    static KakaoProfileResult result(Map<String,Object> m) {
        closed(m, Set.of("status", "replayed"), Set.of("challenge", "profile"));
        String status = Json.string(m, "status");
        Results.protocol(STATUSES.contains(status) && m.get("replayed") instanceof Boolean);
        return new KakaoProfileResult(status, (Boolean) m.get("replayed"),
            m.containsKey("challenge") ? challenge(m.get("challenge")) : null,
            m.containsKey("profile") ? profile(m.get("profile")) : null);
    }

    static KakaoProfilePage page(Map<String,Object> m, KakaoProfileQuery query) {
        closed(m, Set.of("profiles", "next_after_id"), Set.of());
        Results.protocol(m.get("profiles") instanceof List<?>);
        List<?> rows = (List<?>) m.get("profiles");
        int limit = query == null || query.limit() == null ? 20 : query.limit();
        String next = Json.string(m, "next_after_id");
        Results.protocol(rows.size() <= limit && (next.isEmpty() || next.matches(ID)));
        List<KakaoProfile> profiles = new ArrayList<>(rows.size());
        Set<String> ids = new LinkedHashSet<>();
        for (Object row : rows) {
            KakaoProfile profile = profile(row);
            Results.protocol(ids.add(profile.id()));
            profiles.add(profile);
        }
        return new KakaoProfilePage(profiles, next);
    }
}
