package dev.msgmcp;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** Pinned endpoints and registered redirect/resource identifiers for a public PKCE client. */
public record OAuthConfiguration(String publicBaseURL, String issuer, String authorizationEndpoint,
    String clientId, String redirectURI, String scope, String resource) {
    public OAuthConfiguration {
        try {
            publicBaseURL = Transport.origin(publicBaseURL); issuer = Transport.origin(issuer);
            URI endpoint = URI.create(authorizationEndpoint);
            Transport.origin(endpoint.getScheme() + "://" + endpoint.getRawAuthority());
            MsgmcpException.require(endpoint.getRawPath().equals("/oauth/consent") && endpoint.getRawQuery() == null
                && endpoint.getRawFragment() == null && endpoint.getUserInfo() == null);
            Inputs.visible(clientId,128); uri(redirectURI,false); uri(resource,true);
            URI redirect = URI.create(redirectURI);
            if (redirect.getRawQuery() != null) for (String key : OAuthSupport.query(redirect.getRawQuery()).keySet())
                MsgmcpException.require(!List.of("code","state","error","error_description").contains(key.toLowerCase(java.util.Locale.ROOT)));
            MsgmcpException.require(scope != null && !scope.isEmpty() && scope.length() <= 512);
            String[] scopes = scope.split(" ",-1);
            MsgmcpException.require(scopes.length <= 64 && new HashSet<>(Arrays.asList(scopes)).size() == scopes.length);
            for (String s : scopes) MsgmcpException.require(s.matches("[A-Za-z0-9._:/-]{1,128}"));
            Arrays.sort(scopes); scope = String.join(" ",scopes);
        } catch (RuntimeException error) { throw new MsgmcpException(MsgmcpException.Kind.VALIDATION); }
    }
    private static void uri(String value, boolean resource) {
        Inputs.visible(value,2048); URI u = URI.create(value);
        MsgmcpException.require(!value.contains("\\") && u.getRawFragment() == null && u.getUserInfo() == null);
        boolean https = "https".equals(u.getScheme()) && u.getHost() != null;
        boolean urn = resource && value.matches("urn:[^:]{2,}:.+");
        boolean custom = u.getHost() == null && u.getPath() != null && u.getPath().startsWith("/")
            && u.getScheme().contains(".") && Arrays.stream(u.getScheme().split("\\.",-1))
                .allMatch(label -> label.matches("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"));
        MsgmcpException.require(https || urn || custom);
    }
    @Override public String toString() { return "OAuthConfiguration[redacted]"; }
}
