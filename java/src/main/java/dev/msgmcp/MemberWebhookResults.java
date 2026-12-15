package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberWebhookModels.*;

/**
 * Projections for head 106. A member this client does not declare is ignored and never projected (forward compatibility). A missing field is a
 * protocol failure, and so is an answer that breaks one of the store's own invariants: a disabled endpoint with no reason, or a pending delivery with no next
 * attempt, would leave a caller unable to tell which half of the answer to believe.
 */
final class MemberWebhookResults {
    private MemberWebhookResults() {}
    static final String ENDPOINT_ID = "whe_[0-9a-f]{32}";
    static final String CURSOR = "[A-Za-z0-9_-]{1,256}";
    // The store's own URL check: https, an authority without user info, and no fragment.
    private static final String URL = "https://[^/?#@\\s]+([/?][^#\\s]*)?";
    private static final String SECRET = "whsec_[A-Za-z0-9_-]{43}";
    private static final long MAXIMUM_VERSION = 9007199254740991L;
    private static final Set<String> ENDPOINT_FIELDS = Set.of("id", "url", "description",
        "event_types", "state", "disabled_reason", "version", "created_at", "updated_at");
    private static final Set<String> TEST_FIELDS = Set.of("delivered", "status_code",
        "error_code", "duration_ms");
    private static final Set<String> DELIVERY_FIELDS = Set.of("event_id", "event_type",
        "message_id", "state", "attempts", "last_status_code", "last_error_code",
        "next_attempt_at", "created_at", "completed_at");

    static boolean url(String value) {
        if (value == null || !value.matches(URL)) return false;
        int bytes = value.getBytes(StandardCharsets.UTF_8).length;
        return bytes >= 9 && bytes <= 2048;
    }
    static boolean description(String value) {
        return value != null && value.codePointCount(0, value.length()) <= 200;
    }
    static boolean version(long value) { return value >= 1 && value <= MAXIMUM_VERSION; }
    static boolean eventTypes(List<WebhookEventType> values) {
        return values != null && !values.isEmpty() && values.size() <= 5
            // An immutable list throws on contains(null), so nulls are found by scanning.
            && values.stream().noneMatch(java.util.Objects::isNull)
            && new HashSet<>(values).size() == values.size();
    }

    private static void closed(Map<String,Object> m, Set<String> fields) {
        Results.protocol(m.keySet().containsAll(fields));
    }
    private static <E extends Enum<E>> E named(Class<E> type, Object value) {
        Results.protocol(value instanceof String);
        for (E one : type.getEnumConstants()) if (one.name().equals(value)) return one;
        throw MsgmcpException.protocol();
    }
    private static WebhookEventType eventType(Object value) {
        for (WebhookEventType one : WebhookEventType.values())
            if (one.wire().equals(value)) return one;
        throw MsgmcpException.protocol();
    }
    private static WebhookErrorCode errorCode(Object value) {
        if (value == null) return null;
        for (WebhookErrorCode one : WebhookErrorCode.values()) if (one.wire().equals(value)) return one;
        throw MsgmcpException.protocol();
    }
    /** A nullable integer bounded to the HTTP status range. */
    private static Integer statusCode(Object value) {
        if (value == null) return null;
        Results.protocol(value instanceof Long n && n >= 100 && n <= 599);
        return ((Long) value).intValue();
    }
    private static Instant optionalInstant(Object value) {
        if (value == null) return null;
        Results.protocol(value instanceof String);
        return Results.instant((String) value);
    }

    static WebhookEndpoint endpoint(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, ENDPOINT_FIELDS);
        String id = Json.string(m, "id");
        String url = Json.string(m, "url");
        String description = Json.string(m, "description");
        long version = Json.number(m, "version");
        Results.protocol(id.matches(ENDPOINT_ID) && url(url) && description(description)
            && version(version) && m.get("event_types") instanceof List<?>);
        List<WebhookEventType> types = new ArrayList<>();
        for (Object one : (List<?>) m.get("event_types")) types.add(eventType(one));
        Results.protocol(eventTypes(types));
        WebhookEndpointState state = named(WebhookEndpointState.class, m.get("state"));
        WebhookDisabledReason reason = null;
        Object rawReason = m.get("disabled_reason");
        if (rawReason != null) {
            for (WebhookDisabledReason one : WebhookDisabledReason.values())
                if (one.wire().equals(rawReason)) reason = one;
            Results.protocol(reason != null);
        }
        // The store holds DISABLED exactly when a reason is recorded.
        Results.protocol((state == WebhookEndpointState.DISABLED) == (reason != null));
        return new WebhookEndpoint(id, url, description, types, state, reason, version,
            Results.instant(Json.string(m, "created_at")),
            Results.instant(Json.string(m, "updated_at")));
    }

    /** An answer about one endpoint must be about the endpoint that was asked. */
    static WebhookEndpoint endpoint(Map<String,Object> m, String expectedId) {
        WebhookEndpoint endpoint = endpoint(m);
        Results.protocol(endpoint.id().equals(expectedId));
        return endpoint;
    }

    static List<WebhookEndpoint> endpoints(Map<String,Object> m) {
        closed(m, Set.of("endpoints"));
        Results.protocol(m.get("endpoints") instanceof List<?> rows && rows.size() <= 10);
        List<WebhookEndpoint> out = new ArrayList<>();
        for (Object one : (List<?>) m.get("endpoints")) out.add(endpoint(one));
        return List.copyOf(out);
    }

    static WebhookEndpointSecret secret(Map<String,Object> m, String expectedId) {
        closed(m, Set.of("endpoint", "secret"));
        String secret = Json.string(m, "secret");
        Results.protocol(secret.matches(SECRET));
        WebhookEndpoint endpoint = endpoint(m.get("endpoint"));
        Results.protocol(expectedId == null || endpoint.id().equals(expectedId));
        return new WebhookEndpointSecret(endpoint, secret);
    }

    static WebhookTestResult test(Map<String,Object> m) {
        closed(m, TEST_FIELDS);
        Results.protocol(m.get("delivered") instanceof Boolean);
        boolean delivered = (Boolean) m.get("delivered");
        Integer status = statusCode(m.get("status_code"));
        WebhookErrorCode error = errorCode(m.get("error_code"));
        long duration = Json.number(m, "duration_ms");
        // A delivered test has nothing to explain; an undelivered one always names a cause, and
        // only a cause a single attempt can produce.
        Results.protocol(duration <= 60000 && delivered == (error == null)
            && (error == null || error.testable()));
        return new WebhookTestResult(delivered, status, error, duration);
    }

    static WebhookDelivery delivery(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, DELIVERY_FIELDS);
        String eventId = Json.string(m, "event_id");
        String messageId = Json.string(m, "message_id");
        long attempts = Json.number(m, "attempts");
        Results.protocol(eventId.matches("evt_[0-9a-f]{32}") && !messageId.isEmpty()
            && messageId.length() <= 128 && attempts <= 12);
        WebhookDeliveryState state = named(WebhookDeliveryState.class, m.get("state"));
        Instant next = optionalInstant(m.get("next_attempt_at"));
        Instant completed = optionalInstant(m.get("completed_at"));
        boolean pending = state == WebhookDeliveryState.PENDING;
        // Pending exactly while a next attempt is scheduled and nothing has completed.
        Results.protocol(pending == (next != null) && pending == (completed == null));
        return new WebhookDelivery(eventId, eventType(m.get("event_type")), messageId, state,
            (int) attempts, statusCode(m.get("last_status_code")),
            errorCode(m.get("last_error_code")), next,
            Results.instant(Json.string(m, "created_at")), completed);
    }

    static WebhookDeliveryPage deliveries(Map<String,Object> m, int limit) {
        closed(m, Set.of("deliveries", "next_cursor"));
        Results.protocol(m.get("deliveries") instanceof List<?> rows && rows.size() <= limit);
        Object cursor = m.get("next_cursor");
        Results.protocol(cursor == null || cursor instanceof String text && text.matches(CURSOR));
        List<WebhookDelivery> out = new ArrayList<>();
        for (Object one : (List<?>) m.get("deliveries")) out.add(delivery(one));
        return new WebhookDeliveryPage(out, (String) cursor);
    }
}
