package dev.msgmcp;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class OAuthSupport {
    static String secret() {
        byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    static boolean opaque(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{43}")) return false;
        byte[] bytes = Base64.getUrlDecoder().decode(value);
        return bytes.length == 32 && Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(value);
    }
    static String challenge(String verifier) {
        try { return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))); }
        catch (java.security.NoSuchAlgorithmException e) { throw MsgmcpException.protocol(); }
    }
    static Map<String,String> query(String raw) {
        Map<String,String> values = new LinkedHashMap<>();
        try {
            for (String pair : raw.split("&",-1)) {
                String[] parts = pair.split("=",2);
                MsgmcpException.require(parts.length == 2);
                String key = URLDecoder.decode(parts[0],StandardCharsets.UTF_8);
                MsgmcpException.require(!values.containsKey(key));
                values.put(key,URLDecoder.decode(parts[1],StandardCharsets.UTF_8));
            }
            return values;
        } catch (RuntimeException e) { throw new MsgmcpException(MsgmcpException.Kind.VALIDATION); }
    }
    static Map<String,Object> request(OAuthConfiguration c, String path, String method, Map<String,Object> input, String bearer, int expected) {
        byte[] bytes = input == null ? null : Json.write(input).getBytes(StandardCharsets.UTF_8);
        MsgmcpException.require(bytes == null || bytes.length <= 16384);
        try {
            var response = new Transport(bearer,true).request(c.publicBaseURL() + path,method,bytes,null,"application/json",16384);
            var headers = response.headers();
            if (response.statusCode() == 204) {
                Results.protocol(expected == 204 && response.body().length == 0
                    && headers.firstValue("content-type").isEmpty() && headers.firstValue("transfer-encoding").isEmpty());
                return Map.of();
            }
            Results.protocol(headers.firstValue("content-type").orElse("").equals("application/json"));
            Map<String,Object> value = Json.object(Json.parse(Transport.decode(response.body())));
            if (response.statusCode() != expected) throw new MsgmcpException(MsgmcpException.Kind.HTTP,response.statusCode());
            return value;
        } finally { if (bytes != null) java.util.Arrays.fill(bytes,(byte)0); }
    }
    static void metadata(Map<String,Object> m, OAuthConfiguration c) {
        // Metadata is extensible (RFC 8414 section 2): keys this SDK does not use are ignored, and
        // every key it uses must be present and exactly as configured.
        Results.protocol(c.issuer().equals(m.get("issuer")) && c.authorizationEndpoint().equals(m.get("authorization_endpoint"))
            && (c.publicBaseURL() + "/oauth/token").equals(m.get("token_endpoint"))
            && (c.publicBaseURL() + "/internal/oauth/introspect").equals(m.get("introspection_endpoint"))
            && List.of("S256").equals(m.get("code_challenge_methods_supported")));
    }
}
