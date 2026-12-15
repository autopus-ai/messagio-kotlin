package dev.msgmcp;

/** Public OAuth authorization-code client using pinned metadata and S256 PKCE. */
public final class PublicOAuthClient {
    private final OAuthConfiguration configuration;
    public PublicOAuthClient(OAuthConfiguration configuration) {
        MsgmcpException.require(configuration != null); this.configuration = configuration;
    }
    public PublicOAuthAttempt beginAuthorization() {
        OAuthSupport.metadata(OAuthSupport.request(configuration,"/.well-known/oauth-authorization-server","GET",null,null,200),configuration);
        return new PublicOAuthAttempt(configuration);
    }
    @Override public String toString() { return "PublicOAuthClient[redacted]"; }
}
