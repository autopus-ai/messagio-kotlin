package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberConsentModels.*;

/**
 * The explicit member OAuth consent routes (OCS01/OCS02). Both are authorised by the member
 * session but are served at the origin root, with neither the workspace nor the console prefix.
 * The preview issues no code; the decision consumes the receipt once. Neither route declares
 * Idempotency-Key, so none is accepted or sent.
 */
public final class MemberConsentApi {
    private static final int MAX_BODY = 32768;
    private final MemberRoutes routes;
    MemberConsentApi(MemberRoutes routes) { this.routes = routes; }

    private static String uri(String value) {
        MsgmcpException.require(value != null && !value.isEmpty() && value.length() <= 2048);
        return value;
    }

    /** OCS01: previews one authorization request. The response type and method are both fixed. */
    public ConsentPreview previewConsent(ConsentPreviewInput input) {
        MsgmcpException.require(input != null && input.clientId() != null
            && input.clientId().matches("[!-~]{1,128}")
            && input.scope() != null && !input.scope().isEmpty() && input.scope().length() <= 512
            && input.state() != null && input.state().matches("[!-~]{1,256}")
            && input.codeChallenge() != null
            && input.codeChallenge().matches(MemberConsentResults.TOKEN));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("client_id", input.clientId());
        body.put("redirect_uri", uri(input.redirectUri()));
        body.put("response_type", "code");
        body.put("scope", input.scope());
        body.put("resource", uri(input.resource()));
        body.put("state", input.state());
        body.put("code_challenge", input.codeChallenge());
        body.put("code_challenge_method", "S256");
        return MemberConsentResults.preview(routes.accept(routes.root("/oauth/consents/preview"),
            "POST", Json.write(body), null, MAX_BODY, 200).body());
    }

    /** OCS02: answers one preview. The two declared arms are projected as two distinct values. */
    public ConsentDecision decideConsent(ConsentDecisionInput input) {
        MsgmcpException.require(input != null && input.receipt() != null
            && input.receipt().matches(MemberConsentResults.TOKEN)
            && input.envelope() != null && input.envelope().matches("[A-Za-z0-9_-]{1,16384}"));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("receipt", input.receipt());
        body.put("envelope", input.envelope());
        body.put("allow", input.allow());
        return MemberConsentResults.decision(routes.accept(routes.root("/oauth/consents/decision"),
            "POST", Json.write(body), null, MAX_BODY, 200).body());
    }
}
