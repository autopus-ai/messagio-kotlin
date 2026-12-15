package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Local item checks in the contract's x-rejection-precedence order, so an item this client
 * refuses carries exactly the code the server would answer. The shared vectors under
 * contracts/v1/crm-vectors pin every rule; the server stays authoritative.
 */
final class CrmIngestValidation {
    private CrmIngestValidation() {}
    private static final Pattern EVENT_NAME = Pattern.compile("[a-z][a-z0-9_.:]{0,63}");
    private static final Pattern EVENT_ID = Pattern.compile("[!-~]{1,128}");
    private static final Pattern ANONYMOUS_ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    static final Pattern USER_ID = Pattern.compile("[^\\x00-\\x1f\\x7f]{1,128}");
    private static final Pattern TIMESTAMP = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,3})?Z");
    private static final Pattern PROPERTY_KEY = Pattern.compile("[A-Za-z0-9_.:-]{1,64}");
    private static final Pattern TRAIT_KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    private static final Pattern PII = Pattern.compile("(^|[_.:-])(phone|mobile|tel|email|mail|rrn|jumin|ssn|card|password|passwd)([_.:-]|$)", Pattern.CASE_INSENSITIVE);
    private static final Set<String> RESERVED = Set.of("email", "name", "external_id");
    private static final Map<String, Set<String>> KEYS = Map.of(
        "track", Set.of("type", "event_id", "event", "anonymous_id", "user_id", "timestamp", "properties", "context"),
        "identify", Set.of("type", "event_id", "anonymous_id", "user_id", "timestamp", "traits", "consent", "context"));
    private static final Map<String, List<String>> CONTEXT = Map.of(
        "library", List.of("name", "version"), "app", List.of("id", "version", "build"), "os", List.of("name", "version"));
    static final DateTimeFormatter INSTANT = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    static boolean eventName(Object name) {
        return name instanceof String s && EVENT_NAME.matcher(s).matches() && !Pattern.compile("[0-9]{6}").matcher(s).find();
    }
    static boolean piiHint(String key) { return PII.matcher(key).find(); }
    static int bytes(Object value) { return CrmIngestJson.write(value).getBytes(StandardCharsets.UTF_8).length; }
    private static boolean scalar(Object value) {
        return value == null || value instanceof Boolean || value instanceof String || CrmIngestJson.finite(value);
    }

    // Depth counts the properties object as 1 and each nested container as one more level.
    private static boolean property(Object value, int depth) {
        if (value instanceof String s) return s.getBytes(StandardCharsets.UTF_8).length <= 1024;
        if (scalar(value)) return true;
        if (depth >= 2) return false;
        if (value instanceof List<?> list) return list.size() <= 64 && list.stream().allMatch(v -> property(v, depth + 1));
        return value instanceof Map<?, ?> map && object(map, depth + 1);
    }
    private static boolean object(Map<?, ?> map, int depth) {
        if (map.size() > 64) return false;
        for (Map.Entry<?, ?> e : map.entrySet())
            if (!(e.getKey() instanceof String k) || !PROPERTY_KEY.matcher(k).matches() || !property(e.getValue(), depth)) return false;
        return true;
    }
    private static String properties(Object value) {
        if (!(value instanceof Map<?, ?> map) || !object(map, 1)) return "properties_invalid";
        return bytes(map) > 8192 ? "properties_too_large" : null;
    }
    /** A secret key's identify may carry traits.email (a non-empty string, or null to remove it) where the email channel runs. */
    private static String traits(Object value, boolean secret) {
        if (!(value instanceof Map<?, ?> map) || map.size() > 100) return "traits_invalid";
        boolean reserved = false;
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (!(e.getKey() instanceof String k) || !TRAIT_KEY.matcher(k).matches() || !scalar(e.getValue())) return "traits_invalid";
            if (e.getValue() instanceof String s && s.codePointCount(0, s.length()) > 256) return "traits_invalid";
            if (secret && k.equals("email")) {
                if (e.getValue() != null && !(e.getValue() instanceof String address && !address.isEmpty())) return "traits_invalid";
                continue;
            }
            reserved |= RESERVED.contains(k);
        }
        return reserved ? "trait_reserved" : null;
    }
    private static String consent(Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) return "consent_invalid";
        for (Map.Entry<?, ?> e : map.entrySet())
            if (!("analytics".equals(e.getKey()) || "marketing".equals(e.getKey())) || !("GRANTED".equals(e.getValue()) || "DENIED".equals(e.getValue())))
                return "consent_invalid";
        return null;
    }
    private static boolean shortString(Object value) { return value instanceof String s && s.codePointCount(0, s.length()) <= 64; }
    private static String context(Object value) {
        if (!(value instanceof Map<?, ?> map)) return "context_invalid";
        for (Map.Entry<?, ?> e : map.entrySet()) {
            Object key = e.getKey();
            if ("locale".equals(key) || "timezone".equals(key)) { if (!shortString(e.getValue())) return "context_invalid"; continue; }
            List<String> fields = CONTEXT.get(key);
            if (fields == null || !(e.getValue() instanceof Map<?, ?> inner)) return "context_invalid";
            for (Map.Entry<?, ?> f : inner.entrySet()) if (!fields.contains(f.getKey()) || !shortString(f.getValue())) return "context_invalid";
            if ("library".equals(key) && !(inner.get("name") instanceof String n && !n.isEmpty() && inner.get("version") instanceof String v && !v.isEmpty()))
                return "context_invalid";
        }
        return bytes(map) > 1024 ? "context_too_large" : null;
    }
    private static boolean timestamp(Object value) {
        if (!(value instanceof String s) || !TIMESTAMP.matcher(s).matches()) return false;
        try { Instant.parse(s); return true; } catch (RuntimeException e) { return false; }
    }

    /** The first refusal in precedence order, or null. client selects the publishable route rules. */
    static String validate(Object value, boolean client, boolean token) {
        if (!(value instanceof Map<?, ?> item) || !(item.get("type") instanceof String type) || !KEYS.containsKey(type)) return "item_invalid";
        for (Object key : item.keySet()) if (!KEYS.get(type).contains(key)) return "item_invalid";
        if (!(item.get("event_id") instanceof String id) || !EVENT_ID.matcher(id).matches()) return "invalid_event_id";
        if (!timestamp(item.get("timestamp"))) return "invalid_timestamp";
        boolean anonymous = item.containsKey("anonymous_id"), user = item.containsKey("user_id");
        if (anonymous && !(item.get("anonymous_id") instanceof String a && ANONYMOUS_ID.matcher(a).matches())) return "invalid_anonymous_id";
        if (user && !(item.get("user_id") instanceof String u && USER_ID.matcher(u).matches())) return "invalid_user_id";
        if (!anonymous && !user) return "identity_missing";
        List<String> codes = new ArrayList<>();
        if (type.equals("track")) {
            codes.add(eventName(item.get("event")) ? null : "invalid_event_name");
            codes.add(item.containsKey("properties") ? properties(item.get("properties")) : null);
        } else {
            codes.add(item.containsKey("traits") ? traits(item.get("traits"), !client) : null);
            codes.add(item.containsKey("consent") ? consent(item.get("consent")) : null);
        }
        codes.add(item.containsKey("context") ? context(item.get("context")) : null);
        for (String code : codes) if (code != null) return code;
        if (client && (user || item.containsKey("traits")) && !token) return "identity_token_required";
        if (client && item.get("consent") instanceof Map<?, ?> c && "GRANTED".equals(c.get("marketing"))) return "consent_not_allowed";
        return null;
    }

    record Clock(String outcome, String timestamp, boolean adjusted) {}

    /** The server's skew correction and time window for one item timestamp. */
    static Clock adjustClock(String receivedAt, String sentAt, String timestamp) {
        long received = Instant.parse(receivedAt).toEpochMilli(), occurred = Instant.parse(timestamp).toEpochMilli();
        boolean adjusted = false;
        if (sentAt != null) {
            long offset = received - Instant.parse(sentAt).toEpochMilli();
            if (Math.abs(offset) > 60_000) { occurred += offset; adjusted = true; }
        }
        if (occurred < received - 2_592_000_000L) return new Clock("too_old", null, adjusted);
        if (occurred > received + 600_000) return new Clock("clamped", INSTANT.format(Instant.ofEpochMilli(received)), true);
        return new Clock("accepted", INSTANT.format(Instant.ofEpochMilli(occurred)), adjusted);
    }

    record Split(List<List<Integer>> chunks, List<Integer> oversize) {}

    /** Greedy in-order cutting: overhead plus every item plus one comma per item after the first. */
    static Split split(List<Integer> sizes, int maxItems, int maxBytes, int overhead) {
        List<List<Integer>> chunks = new ArrayList<>();
        List<Integer> oversize = new ArrayList<>(), current = new ArrayList<>();
        long used = overhead;
        for (int index = 0; index < sizes.size(); index++) {
            int size = sizes.get(index);
            if ((long) overhead + size > maxBytes) { oversize.add(index); continue; }
            if (current.size() == maxItems || used + (current.isEmpty() ? size : size + 1) > maxBytes) {
                chunks.add(current); current = new ArrayList<>(); used = overhead;
            }
            used += current.isEmpty() ? size : size + 1;
            current.add(index);
        }
        if (!current.isEmpty()) chunks.add(current);
        return new Split(chunks, oversize);
    }
}
