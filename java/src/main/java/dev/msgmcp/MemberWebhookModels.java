package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for head 106's member webhook endpoint rows (WH01-WH07).
 *
 * THE SECRET EXISTS ON TWO ANSWERS ONLY. {@link WebhookEndpointSecret} is what create and
 * rotate-secret return, and it is the one type that holds a secret; {@link WebhookEndpoint} has
 * no secret component because the server stores the secret sealed and never reads it back to a
 * member. The secret type's {@code toString} is redacted so a logged answer does not leak it.
 *
 * Every vocabulary the contract closes is an enum here, and the wire spelling lives on the
 * constant, so a value outside the contract can neither be sent nor silently received.
 */
public final class MemberWebhookModels {
    private MemberWebhookModels() {}

    /** The five message lifecycle events an endpoint may subscribe to. */
    public enum WebhookEventType {
        MESSAGE_ACCEPTED("message.accepted"),
        MESSAGE_PROVIDER_ACCEPTED("message.provider_accepted"),
        MESSAGE_DELIVERED("message.delivered"),
        MESSAGE_FAILED("message.failed"),
        MESSAGE_FALLBACK("message.fallback");
        private final String wire;
        WebhookEventType(String wire) { this.wire = wire; }
        /** The contract's spelling, as sent and received. */
        public String wire() { return wire; }
    }

    /** An endpoint either receives deliveries or does not; a deleted one is never answered. */
    public enum WebhookEndpointState { ACTIVE, DISABLED }

    /**
     * Why a DISABLED endpoint stopped: a member turned it off, the receiver answered 410, or the
     * server's circuit breaker stopped it after a long run of failed attempts.
     */
    public enum WebhookDisabledReason {
        MANUAL("manual"), GONE("gone"), FAILING("failing");
        private final String wire;
        WebhookDisabledReason(String wire) { this.wire = wire; }
        public String wire() { return wire; }
    }

    /** A delivery is pending a further attempt, or settled one way or the other. */
    public enum WebhookDeliveryState { PENDING, SUCCEEDED, FAILED }

    /**
     * Why an attempt did not succeed. A test send can only report the first five; the last three
     * describe a delivery the dispatcher gave up on and appear in delivery history alone.
     */
    public enum WebhookErrorCode {
        HTTP_STATUS("http_status", true), TIMEOUT("timeout", true),
        CONNECTION_FAILED("connection_failed", true),
        DESTINATION_REFUSED("destination_refused", true), TLS_FAILED("tls_failed", true),
        ENDPOINT_DISABLED("endpoint_disabled", false), ENDPOINT_GONE("endpoint_gone", false),
        ATTEMPTS_EXHAUSTED("attempts_exhausted", false);
        private final String wire;
        private final boolean testable;
        WebhookErrorCode(String wire, boolean testable) { this.wire = wire; this.testable = testable; }
        public String wire() { return wire; }
        /** Whether a WH06 test send may answer this code. */
        public boolean testable() { return testable; }
    }

    /** One registered endpoint. {@code disabledReason} is null exactly when it is ACTIVE. */
    public record WebhookEndpoint(String id, String url, String description,
        List<WebhookEventType> eventTypes, WebhookEndpointState state,
        WebhookDisabledReason disabledReason, long version, Instant createdAt, Instant updatedAt) {
        public WebhookEndpoint { eventTypes = List.copyOf(eventTypes); }
    }

    /** WH02 and WH05's answer: the endpoint and its signing secret, shown this once. */
    public record WebhookEndpointSecret(WebhookEndpoint endpoint, String secret) {
        @Override public String toString() {
            return "WebhookEndpointSecret[endpoint=" + endpoint + ", secret=redacted]";
        }
    }

    /** WH02's request. A null description is omitted; the server then stores an empty one. */
    public record WebhookEndpointInput(String url, String description,
        List<WebhookEventType> eventTypes) {}

    /**
     * WH03's request: the version the caller read and at least one change. A null component is
     * left unchanged; an empty description clears it.
     */
    public record WebhookEndpointPatch(long expectedVersion, String url, String description,
        List<WebhookEventType> eventTypes, WebhookEndpointState state) {}

    /** WH06's answer. A test that was not delivered always names why. */
    public record WebhookTestResult(boolean delivered, Integer statusCode,
        WebhookErrorCode errorCode, long durationMs) {}

    /** WH07's query; a null component is not sent and the server's default applies. */
    public record WebhookDeliveryQuery(Integer limit, String cursor) {}

    /**
     * One event's delivery to the endpoint. {@code nextAttemptAt} is set exactly while it is
     * PENDING and {@code completedAt} exactly once it settled.
     */
    public record WebhookDelivery(String eventId, WebhookEventType eventType, String messageId,
        WebhookDeliveryState state, int attempts, Integer lastStatusCode,
        WebhookErrorCode lastErrorCode, Instant nextAttemptAt, Instant createdAt,
        Instant completedAt) {}

    /** WH07's answer; a null cursor means there is no further page. */
    public record WebhookDeliveryPage(List<WebhookDelivery> deliveries, String nextCursor) {
        public WebhookDeliveryPage { deliveries = List.copyOf(deliveries); }
    }
}
