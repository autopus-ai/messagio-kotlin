package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Receiver-side verification of a head 106 webhook delivery.
 *
 * A delivery carries {@code Msgmcp-Timestamp} (unix seconds) and {@code Msgmcp-Signature}: one or
 * more comma-separated {@code v1=<64 lowercase hex>} entries, each an HMAC-SHA256 of
 * {@code <timestamp>.<raw body>} keyed by the UTF-8 bytes of the whole {@code whsec_} secret.
 * Several entries exist so a receiver keeps accepting while a secret rotation overlaps; any one
 * matching v1 entry is enough, and entries of another version are ignored rather than compared.
 *
 * TWO OUTCOMES, SPLIT BY WHO SUPPLIED THE INPUT. Everything that arrived with the request is
 * untrusted, so {@code verify} answers {@code false} for it and never throws: a missing, oversized
 * or malformed signature header, one with no well-formed v1 entry, a missing or non-decimal
 * timestamp, a timestamp outside the tolerance window, a tampered body and a signature matching
 * no v1 entry are all the ordinary "reject this request" answer. Only the caller's own misuse
 * raises {@link MsgmcpException} of kind {@link MsgmcpException.Kind#VALIDATION}: a null or
 * malformed secret (not {@code whsec_} plus 43 base64url characters), a null payload, a negative
 * tolerance or no clock. The exception exists so a mis-copied secret surfaces as a defect instead
 * of as every delivery quietly failing. The TypeScript SDK draws the same line.
 *
 * Verify over the raw received bytes, never a re-serialisation of parsed JSON: the signature
 * covers the exact body the sender wrote.
 */
public final class WebhookSignature {
    /** The window the contract's senders and receivers agree on when none is stated. */
    public static final Duration DEFAULT_TOLERANCE = Duration.ofSeconds(300);
    /** Rotation overlap needs a handful of entries; anything near this bound is not a header. */
    private static final int MAXIMUM_HEADER = 2048;
    private static final String SECRET = "whsec_[A-Za-z0-9_-]{43}";
    // Twelve digits reach the year 33658, and the bound keeps the parse inside a long.
    private static final String TIMESTAMP = "[0-9]{1,12}";
    private static final String ENTRY = "v1=[0-9a-f]{64}";
    private WebhookSignature() {}

    /** Verifies against the system clock with {@link #DEFAULT_TOLERANCE}. */
    public static boolean verify(byte[] payload, String signatureHeader, String timestampHeader,
            String secret) {
        return verify(payload, signatureHeader, timestampHeader, secret, DEFAULT_TOLERANCE,
            Clock.systemUTC());
    }

    /** The body as received text; it is signed as its UTF-8 bytes. */
    public static boolean verify(String payload, String signatureHeader, String timestampHeader,
            String secret) {
        return verify(utf8(payload), signatureHeader, timestampHeader, secret);
    }

    /** Verifies at a stated instant with {@link #DEFAULT_TOLERANCE}. */
    public static boolean verify(byte[] payload, String signatureHeader, String timestampHeader,
            String secret, Instant now) {
        return verify(payload, signatureHeader, timestampHeader, secret, DEFAULT_TOLERANCE, now);
    }

    /** The text overload of {@link #verify(byte[], String, String, String, Instant)}. */
    public static boolean verify(String payload, String signatureHeader, String timestampHeader,
            String secret, Instant now) {
        return verify(utf8(payload), signatureHeader, timestampHeader, secret, DEFAULT_TOLERANCE,
            now);
    }

    /** Verifies at the clock's current instant with the caller's tolerance. */
    public static boolean verify(byte[] payload, String signatureHeader, String timestampHeader,
            String secret, Duration tolerance, Clock clock) {
        MsgmcpException.require(clock != null);
        return verify(payload, signatureHeader, timestampHeader, secret, tolerance, clock.instant());
    }

    /** The text overload of {@link #verify(byte[], String, String, String, Duration, Instant)}. */
    public static boolean verify(String payload, String signatureHeader, String timestampHeader,
            String secret, Duration tolerance, Instant now) {
        return verify(utf8(payload), signatureHeader, timestampHeader, secret, tolerance, now);
    }

    /**
     * The check every overload reaches. A timestamp exactly {@code tolerance} away from
     * {@code now}, in either direction, is still accepted.
     */
    public static boolean verify(byte[] payload, String signatureHeader, String timestampHeader,
            String secret, Duration tolerance, Instant now) {
        // Configuration first, so a mis-copied secret is reported even for a forged request.
        MsgmcpException.require(secret != null && secret.matches(SECRET));
        MsgmcpException.require(tolerance != null && !tolerance.isNegative() && now != null);
        MsgmcpException.require(payload != null);
        // The two headers came with the request, so a sender's garbage is a refusal, not a defect.
        if (timestampHeader == null || !timestampHeader.matches(TIMESTAMP)) return false;
        List<byte[]> candidates = entries(signatureHeader);
        if (candidates.isEmpty()) return false;
        Instant signedAt = Instant.ofEpochSecond(Long.parseLong(timestampHeader));
        // The signature is checked even for a stale delivery so the time taken does not tell an
        // attacker which of the two checks refused it.
        byte[] expected = mac(secret, timestampHeader, payload);
        boolean matched = false;
        for (byte[] candidate : candidates) matched |= MessageDigest.isEqual(expected, candidate);
        return matched && Duration.between(signedAt, now).abs().compareTo(tolerance) <= 0;
    }

    /** The decoded well-formed v1 entries; empty when the header is missing or not a signature. */
    private static List<byte[]> entries(String header) {
        List<byte[]> out = new ArrayList<>();
        if (header == null || header.length() > MAXIMUM_HEADER) return out;
        for (String raw : header.split(",", -1)) {
            String entry = raw.strip();
            if (entry.matches(ENTRY)) out.add(HexFormat.of().parseHex(entry.substring(3)));
        }
        return out;
    }

    private static byte[] mac(String secret, String timestamp, byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.US_ASCII));
            mac.update((byte) '.');
            return mac.doFinal(payload);
        } catch (GeneralSecurityException e) {
            // Every Java SE runtime ships HmacSHA256, so this is a broken runtime, not an input.
            throw MsgmcpException.protocol();
        }
    }

    private static byte[] utf8(String payload) {
        MsgmcpException.require(payload != null);
        return payload.getBytes(StandardCharsets.UTF_8);
    }
}
