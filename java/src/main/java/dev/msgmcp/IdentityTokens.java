package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signs the identity token a browser or app presents with a publishable ingest key to attach a
 * user id. The customer's backend holds the workspace identity secret; the device holds only
 * the token. The format is the contract's identity_token: a compact HS256 JWS whose header is
 * exactly {"alg","kid"} and whose claims are exactly {"wid","sub","iat","exp"}, in that order,
 * without whitespace, so every SDK emits byte-identical tokens for the same input.
 */
public final class IdentityTokens {
    private IdentityTokens() {}
    private static final Pattern SECRET = Pattern.compile("msk_id_[A-Za-z0-9_-]{43}");
    private static final Pattern KID = Pattern.compile("ik_[0-9a-f]{16}");
    private static final Pattern WORKSPACE = Pattern.compile("[!-~]{1,128}");
    /** The longest lifetime the server accepts. */
    public static final Duration MAX_TTL = Duration.ofDays(7);

    /** Signs a token issued now. */
    public static String sign(String externalId, String workspaceId, Duration ttl, String secret, String kid) {
        return sign(externalId, workspaceId, ttl, Instant.now(), secret, kid);
    }

    /**
     * Signs a token issued at issuedAt (truncated to whole seconds). ttl is whole seconds from one
     * second to seven days. The HMAC key is the UTF-8 bytes of the whole secret string, prefix
     * included. The secret never appears in an exception.
     */
    public static String sign(String externalId, String workspaceId, Duration ttl, Instant issuedAt, String secret, String kid) {
        MsgmcpException.require(secret != null && SECRET.matcher(secret).matches());
        MsgmcpException.require(kid != null && KID.matcher(kid).matches());
        MsgmcpException.require(externalId != null && CrmIngestValidation.USER_ID.matcher(externalId).matches());
        MsgmcpException.require(workspaceId != null && WORKSPACE.matcher(workspaceId).matches());
        MsgmcpException.require(ttl != null && ttl.getNano() == 0 && ttl.getSeconds() >= 1 && ttl.compareTo(MAX_TTL) <= 0);
        MsgmcpException.require(issuedAt != null && issuedAt.getEpochSecond() >= 0);
        long iat = issuedAt.getEpochSecond();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256"); header.put("kid", kid);
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("wid", workspaceId); claims.put("sub", externalId); claims.put("iat", iat); claims.put("exp", iat + ttl.getSeconds());
        String signing = segment(header) + "." + segment(claims);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signature = mac.doFinal(signing.getBytes(StandardCharsets.US_ASCII));
            return signing + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        } catch (GeneralSecurityException e) {
            // Every JDK ships HmacSHA256; reaching this means a broken runtime, not bad input.
            throw MsgmcpException.protocol();
        }
    }

    private static String segment(Map<String, Object> value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(CrmIngestJson.write(value).getBytes(StandardCharsets.UTF_8));
    }
}
