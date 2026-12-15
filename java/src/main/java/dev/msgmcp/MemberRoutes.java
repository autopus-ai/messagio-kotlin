package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Shared member-session routing for the family clients: one origin, one workspace and one
 * session credential, so the credential handling and the framing bounds are stated once.
 */
final class MemberRoutes {
    private final String origin;
    private final String workspace;
    private final Transport transport;
    MemberRoutes(String memberBaseURL, String sessionToken, String workspaceId) {
        origin = Transport.origin(memberBaseURL);
        MsgmcpException.require(workspaceId != null && MemberResults.identifier(workspaceId));
        workspace = workspaceId;
        transport = Transport.session(sessionToken);
    }
    String workspace() { return workspace; }
    /** The workspace-scoped member surface. */
    String v1(String suffix) { return origin + "/v1/workspaces/" + workspace + suffix; }
    /** The console surface, which is served under /api/v1. */
    String api(String suffix) { return origin + "/api/v1/workspaces/" + workspace + suffix; }
    /** The account-scoped surface, which carries no workspace segment. */
    String account(String suffix) { return origin + "/v1/account" + suffix; }
    /**
     * An origin-root surface. The two OAuth consent routes are member-session authorised but
     * carry neither the workspace nor the console prefix, so they are routed from the origin.
     */
    String root(String path) {
        MsgmcpException.require(path.startsWith("/"));
        return origin + path;
    }
    Map<String,Object> read(String url) {
        return transport.json(url, "GET", null, null, null, 200);
    }
    Map<String,Object> get(String url, int status) {
        return transport.json(url, "GET", null, null, null, status);
    }
    /** A read whose declared projection is a top-level JSON array. */
    java.util.List<Object> readArray(String url) {
        return transport.jsonArray(url, "GET", null, 200);
    }
    /**
     * A write whose declared projection is a top-level JSON array. It carries no idempotency
     * key, because no route that answers this shape declares one.
     */
    java.util.List<Object> acceptArray(String url, String method, String body, int maximumBodyBytes) {
        byte[] bytes = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        MsgmcpException.require(bytes == null || bytes.length <= maximumBodyBytes);
        return transport.jsonArray(url, method, bytes, 200);
    }
    /**
     * A mutation always carries the caller's own idempotency key; none is minted here. The
     * body bound is the route's own declared maximum, defaulting to the envelope bound.
     */
    Map<String,Object> mutate(String url, String method, String body, String idempotencyKey, int status) {
        return accept(url, method, body, idempotencyKey, 16384, status).body();
    }
    /**
     * A route that answers one status on first acceptance and another on an exact replay
     * declares both; the caller states them so a replay is not reported as an HTTP failure.
     */
    Transport.JsonResponse accept(String url, String method, String body, String idempotencyKey,
            int maximumBodyBytes, int... statuses) {
        if (idempotencyKey != null) Inputs.visible(idempotencyKey, 128);
        byte[] bytes = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        MsgmcpException.require(bytes == null || bytes.length <= maximumBodyBytes);
        return transport.jsonResponse(url, method, bytes, idempotencyKey,
            bytes == null ? null : "application/json", statuses);
    }
    /** A route that declares 204: an empty, unframed response and no projected value. */
    void remove(String url, String method, String body, String idempotencyKey) {
        if (idempotencyKey != null) Inputs.visible(idempotencyKey, 128);
        transport.noContent(url, method, body == null ? null : body.getBytes(StandardCharsets.UTF_8), idempotencyKey);
    }
}
