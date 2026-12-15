package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/** Single-use authorization attempt. Invalid callbacks do not consume a valid attempt. */
public final class PublicOAuthAttempt {
    public record Completion(String status, PublicOAuthSession session) {}
    private final OAuthConfiguration config;
    private String state = OAuthSupport.secret();
    private String verifier = OAuthSupport.secret();
    private String url;
    private boolean used;
    PublicOAuthAttempt(OAuthConfiguration config) {
        this.config = config;
        while (state.equals(verifier)) verifier = OAuthSupport.secret();
        Map<String,String> params = new LinkedHashMap<>();
        params.put("client_id",config.clientId()); params.put("redirect_uri",config.redirectURI());
        params.put("response_type","code"); params.put("scope",config.scope()); params.put("resource",config.resource());
        params.put("state",state); params.put("code_challenge",OAuthSupport.challenge(verifier)); params.put("code_challenge_method","S256");
        url = config.authorizationEndpoint() + Inputs.query(params);
    }
    public synchronized String authorizationURL() { MsgmcpException.require(!used); return url; }
    public synchronized Completion complete(String callbackURL) {
        MsgmcpException.require(!used);
        if (Thread.currentThread().isInterrupted()) throw new MsgmcpException(MsgmcpException.Kind.ABORTED);
        Inputs.visible(callbackURL,4096);
        String redirect = config.redirectURI();
        String prefix = redirect + (redirect.endsWith("?") || redirect.endsWith("&") ? "" : redirect.contains("?") ? "&" : "?");
        MsgmcpException.require(callbackURL.startsWith(prefix) && !callbackURL.contains("#") && !callbackURL.contains("\\"));
        Map<String,String> params = OAuthSupport.query(callbackURL.substring(prefix.length()));
        // RFC 9207: an iss parameter, when present, must name the configured issuer.
        boolean issued = params.containsKey("iss");
        MsgmcpException.require(!issued || config.issuer().equals(params.get("iss")));
        MsgmcpException.require(params.size() == (issued ? 3 : 2) && OAuthSupport.opaque(params.get("state"))
            && MessageDigest.isEqual(state.getBytes(StandardCharsets.US_ASCII),params.get("state").getBytes(StandardCharsets.US_ASCII)));
        boolean denied = "access_denied".equals(params.get("error"));
        MsgmcpException.require(denied || OAuthSupport.opaque(params.get("code")));
        String secret = verifier; cancel();
        if (denied) return new Completion("denied",null);
        var result = OAuthSupport.request(config,"/oauth/token","POST",Map.of("grant_type","authorization_code",
            "client_id",config.clientId(),"code",params.get("code"),"redirect_uri",config.redirectURI(),
            "code_verifier",secret,"scope",config.scope(),"resource",config.resource()),null,200);
        return new Completion("authorized",new PublicOAuthSession(config,result));
    }
    public synchronized void cancel() { used = true; state = ""; verifier = ""; url = ""; }
    @Override public String toString() { return "PublicOAuthAttempt[redacted]"; }
}
