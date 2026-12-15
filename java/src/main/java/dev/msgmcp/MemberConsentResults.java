package dev.msgmcp;

import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberConsentModels.*;

/**
 * Projections for the OAuth consent routes. The decision answer is declared as a choice of
 * two arms, so a body carrying both a code and an error, or neither, is a protocol failure.
 */
final class MemberConsentResults {
    private MemberConsentResults() {}

    static final String TOKEN = "[A-Za-z0-9_-]{43}";
    private static final Set<String> PREVIEW = Set.of("receipt", "envelope", "expires_at",
        "client_id", "client_type", "workspace_id", "scope", "resource", "redirect_uri");

    private static String uri(Map<String,Object> m, String key) {
        String value = Json.string(m, key);
        Results.protocol(!value.isEmpty() && value.length() <= 2048);
        return value;
    }
    private static String state(Map<String,Object> m) {
        String value = Json.string(m, "state");
        Results.protocol(value.matches("[!-~]{1,256}"));
        return value;
    }

    static ConsentPreview preview(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(PREVIEW));
        String type = Json.string(m, "client_type");
        String scope = Json.string(m, "scope");
        Results.protocol(Json.string(m, "receipt").matches(TOKEN)
            && Json.string(m, "envelope").matches("[A-Za-z0-9_-]{1,16384}")
            && Json.string(m, "client_id").matches("[!-~]{1,128}")
            && (type.equals("PUBLIC") || type.equals("CONFIDENTIAL"))
            && Json.string(m, "workspace_id").matches("[!-~]{1,128}")
            && !scope.isEmpty() && scope.length() <= 512);
        String expires = Json.string(m, "expires_at");
        Results.protocol(expires.endsWith("Z"));
        return new ConsentPreview(Json.string(m, "receipt"), Json.string(m, "envelope"),
            Results.instant(expires), Json.string(m, "client_id"), type,
            Json.string(m, "workspace_id"), scope, uri(m, "resource"), uri(m, "redirect_uri"));
    }

    static ConsentDecision decision(Map<String,Object> m) {
        Results.protocol(m.containsKey("redirect_uri") && m.containsKey("state")
            && m.containsKey("code") != m.containsKey("error"));
        if (m.containsKey("code")) {
            Results.protocol(Json.string(m, "code").matches(TOKEN));
            return new ConsentGranted(uri(m, "redirect_uri"), state(m), Json.string(m, "code"));
        }
        Results.protocol(Json.string(m, "error").equals("access_denied"));
        return new ConsentDenied(uri(m, "redirect_uri"), state(m), "access_denied");
    }
}
