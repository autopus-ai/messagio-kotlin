package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberWebhookModels.*;

/**
 * Head 106's member surface: the workspace's delivery-result webhook endpoints (WH01-WH07). Every
 * row is OWNER/ADMIN; a viewer meets the server's 403.
 *
 * NO ROW DECLARES AN IDEMPOTENCY KEY, so none is sent and no method takes one. The edits are
 * guarded instead by the caller's expected version (WH03, WH05), and a create or delete whose
 * outcome is unknown is reconciled by listing: a repeated create of the same URL is refused as
 * 409 {@code webhook_endpoint_duplicate} rather than registering it twice.
 *
 * THE SECRET IS ANSWERED TWICE AND NEVER READ BACK. Create and rotate-secret return it in a
 * {@link WebhookEndpointSecret}; nothing else can. Verify deliveries with
 * {@link WebhookSignature#verify}.
 *
 * Declared refusals reach the caller as their own codes: 409 {@code webhook_version_conflict},
 * {@code webhook_endpoint_duplicate}, {@code webhook_endpoint_limit_reached} and
 * {@code webhook_endpoint_disabled}, 429 {@code webhook_test_rate_limited} and 503
 * {@code webhooks_unavailable} while the feature is gated off.
 */
public final class MemberWebhookApi {
    /** The declared request bounds of WH02/WH03 and WH05. */
    private static final int ENDPOINT_BYTES = 8192;
    private static final int VERSION_BYTES = 1024;
    private static final int DEFAULT_LIMIT = 50;
    private final MemberRoutes routes;
    MemberWebhookApi(MemberRoutes routes) { this.routes = routes; }

    private String base() { return routes.v1("/webhook-endpoints"); }
    private String one(String endpointId) {
        MsgmcpException.require(endpointId != null
            && endpointId.matches(MemberWebhookResults.ENDPOINT_ID));
        return base() + "/" + endpointId;
    }

    /** WH01. At most ten endpoints exist, so the list is never paged. */
    public List<WebhookEndpoint> listWebhookEndpoints() {
        return MemberWebhookResults.endpoints(routes.read(base()));
    }

    /** WH02. The answer carries the signing secret; store it now, it is not shown again. */
    public WebhookEndpointSecret createWebhookEndpoint(WebhookEndpointInput input) {
        MsgmcpException.require(input != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("url", url(input.url()));
        if (input.description() != null) body.put("description", description(input.description()));
        body.put("event_types", eventTypes(input.eventTypes()));
        return MemberWebhookResults.secret(routes.accept(base(), "POST", Json.write(body), null,
            ENDPOINT_BYTES, 201).body(), null);
    }

    /** WH03: a partial update at the version the caller read; at least one field must change. */
    public WebhookEndpoint updateWebhookEndpoint(String endpointId, WebhookEndpointPatch patch) {
        String url = one(endpointId);
        MsgmcpException.require(patch != null && MemberWebhookResults.version(patch.expectedVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.url() != null) body.put("url", url(patch.url()));
        if (patch.description() != null) body.put("description", description(patch.description()));
        if (patch.eventTypes() != null) body.put("event_types", eventTypes(patch.eventTypes()));
        if (patch.state() != null) body.put("state", patch.state().name());
        // The contract's minProperties: an update that changes nothing is not a request.
        MsgmcpException.require(body.size() >= 2);
        return MemberWebhookResults.endpoint(routes.accept(url, "PATCH", Json.write(body), null,
            ENDPOINT_BYTES, 200).body(), endpointId);
    }

    /** WH04. Bodyless and answered 204, so there is nothing to project. */
    public void deleteWebhookEndpoint(String endpointId) {
        routes.remove(one(endpointId), "DELETE", null, null);
    }

    /** WH05. The answer carries the new secret, shown once like the first. */
    public WebhookEndpointSecret rotateWebhookSecret(String endpointId, long expectedVersion) {
        String url = one(endpointId) + "/rotate-secret";
        MsgmcpException.require(MemberWebhookResults.version(expectedVersion));
        return MemberWebhookResults.secret(routes.accept(url, "POST",
            MemberResults.expectedVersionBody(expectedVersion), null, VERSION_BYTES, 200).body(),
            endpointId);
    }

    /**
     * WH06. A bodyless POST that sends one signed {@code webhook.test} event now and reports the
     * receiver's answer, so a member can prove an endpoint before real events reach it.
     */
    public WebhookTestResult testWebhookEndpoint(String endpointId) {
        return MemberWebhookResults.test(routes.accept(one(endpointId) + "/test", "POST", null,
            null, 0, 200).body());
    }

    /** WH07. A null query sends nothing and reads the server's default page of 50. */
    public WebhookDeliveryPage listWebhookDeliveries(String endpointId, WebhookDeliveryQuery query) {
        String url = one(endpointId) + "/deliveries";
        Map<String,String> values = new LinkedHashMap<>();
        int limit = DEFAULT_LIMIT;
        if (query != null && query.limit() != null) {
            MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
            limit = query.limit();
            values.put("limit", String.valueOf(limit));
        }
        if (query != null && query.cursor() != null) {
            MsgmcpException.require(query.cursor().matches(MemberWebhookResults.CURSOR));
            values.put("cursor", query.cursor());
        }
        return MemberWebhookResults.deliveries(routes.read(url + Inputs.query(values)), limit);
    }

    private static String url(String value) {
        MsgmcpException.require(MemberWebhookResults.url(value));
        return value;
    }
    private static String description(String value) {
        MsgmcpException.require(MemberWebhookResults.description(value));
        Inputs.bytes(value, 800, false);
        return value;
    }
    private static List<String> eventTypes(List<WebhookEventType> values) {
        MsgmcpException.require(MemberWebhookResults.eventTypes(values));
        return values.stream().map(WebhookEventType::wire).toList();
    }
}
