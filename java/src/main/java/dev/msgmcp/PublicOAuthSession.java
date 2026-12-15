package dev.msgmcp;

import java.time.Instant;
import java.util.Map;

/** In-memory tokens; no refresh/retry automation or token serialization. */
public final class PublicOAuthSession {
    public record Identity(String subject, String clientId, String scope, String resource) {}
    private final OAuthConfiguration config;
    private final Instant expires;
    private String access;
    private String refresh;
    private boolean closed;
    PublicOAuthSession(OAuthConfiguration config, Map<String,Object> tokens) {
        this.config = config;
        access = Json.string(tokens,"access_token"); refresh = Json.string(tokens,"refresh_token");
        Results.protocol(tokens.size() == 6 && OAuthSupport.opaque(access) && OAuthSupport.opaque(refresh) && !access.equals(refresh)
            && "Bearer".equals(tokens.get("token_type")) && Long.valueOf(3600).equals(tokens.get("expires_in"))
            && config.scope().equals(tokens.get("scope")) && config.resource().equals(tokens.get("resource")));
        expires = Instant.now().plusSeconds(3600);
    }
    public Instant expiresAt() { return expires; }
    private void usable() { MsgmcpException.require(!closed && Instant.now().isBefore(expires)); }
    public synchronized Identity getIdentity() {
        usable();
        var value = OAuthSupport.request(config,"/oauth/me","GET",null,access,200); usable();
        String raw = Json.write(value);
        Results.protocol(!raw.contains(access) && !raw.contains(refresh) && value.size() == 4
            && config.clientId().equals(value.get("client_id")) && config.scope().equals(value.get("scope"))
            && config.resource().equals(value.get("resource")));
        String sub = Json.string(value,"sub"); Results.protocol(sub.matches("[!-~]{1,128}"));
        return new Identity(sub,config.clientId(),config.scope(),config.resource());
    }
    public synchronized void logout() {
        if (Thread.currentThread().isInterrupted()) throw new MsgmcpException(MsgmcpException.Kind.ABORTED);
        MsgmcpException.require(!closed);
        String token = access; closed = true; access = ""; refresh = "";
        OAuthSupport.request(config,"/oauth/logout","POST",null,token,204);
    }
    @Override public String toString() { return "PublicOAuthSession[redacted]"; }
}
