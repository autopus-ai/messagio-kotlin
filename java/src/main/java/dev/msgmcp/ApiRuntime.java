package dev.msgmcp;

import dev.msgmcp.sdk.generated.Defaults;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The runtime core behind every generated operation: explicit caller-supplied origins, the
 * client-bound workspace, bearer credentials, path escaping, the canonical JSON encoder, the
 * Idempotency-Key (the caller's when required; the caller's or a generated UUID v4 when optional),
 * the per-operation caps and strict decoding. A request is built once per call; a call the contract
 * marks safe may send it again under {@link RetryPolicy}, and it never follows a redirect. A failure
 * of a keyed call reports the key it sent ({@link MsgmcpException#idempotencyKey()}) and the attempts
 * ({@link MsgmcpException#attempts()}). A 202 {@code post_approval_pending} answer
 * raises {@link PostApprovalPendingException}.
 */
public final class ApiRuntime {
    static final String USER_AGENT = "msgmcp-sdk-java/0.1.0";
    private final Map<String, String> origins;
    private final String apiKey, ingestKey, publishableKey, workspaceId;
    private final HttpExchange exchange;
    private final Duration timeout;
    private final RetryOptions retry;
    private final RetryPolicy.Clock clock;

    /** A copy with another maxRetries, for one call or a group of them; see {@link RetryOptions}. */
    public ApiRuntime withMaxRetries(int maxRetries) {
        return new ApiRuntime(this, new RetryOptions(maxRetries, retry.totalTimeout()));
    }

    private ApiRuntime(ApiRuntime other, RetryOptions retry) {
        origins = other.origins;
        apiKey = other.apiKey;
        ingestKey = other.ingestKey;
        publishableKey = other.publishableKey;
        workspaceId = other.workspaceId;
        exchange = other.exchange;
        timeout = other.timeout;
        clock = other.clock;
        this.retry = retry;
    }

    private ApiRuntime(Builder b) {
        Map<String, String> o = new LinkedHashMap<>();
        if (b.publicOrigin != null) o.put("public", Transport.origin(b.publicOrigin));
        if (b.p5Origin != null) o.put("p5", Transport.origin(b.p5Origin));
        if (b.crmIngestOrigin != null) o.put("crm_ingest", Transport.origin(b.crmIngestOrigin));
        origins = Map.copyOf(o);
        apiKey = b.apiKey == null ? null : secret(b.apiKey);
        ingestKey = b.ingestKey == null ? null : secret(b.ingestKey);
        publishableKey = b.publishableKey == null ? null : ApiRequests.visible(b.publishableKey, 256);
        workspaceId = b.workspaceId == null ? null : ApiRequests.segment(b.workspaceId);
        exchange = b.exchange != null ? b.exchange : HttpExchange.standard(b.timeout);
        timeout = b.timeout;
        retry = new RetryOptions(b.maxRetries, b.totalTimeout);
        clock = b.clock != null ? b.clock : RetryPolicy.SYSTEM;
    }

    private static String secret(String key) {
        MsgmcpException.require(key.length() <= 256 && key.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"));
        return key;
    }

    public static Builder builder() { return new Builder(); }

    /** Configuration: every origin and credential is explicit; nothing is read from the environment. */
    public static final class Builder {
        private String publicOrigin, p5Origin, crmIngestOrigin, apiKey, ingestKey, publishableKey, workspaceId;
        private HttpExchange exchange;
        private Duration timeout = Duration.ofSeconds(Defaults.TIMEOUT_SECONDS);
        private Integer maxRetries;
        private Duration totalTimeout;
        private RetryPolicy.Clock clock;
        private Builder() {}
        public Builder publicOrigin(String value) { publicOrigin = value; return this; }
        public Builder p5Origin(String value) { p5Origin = value; return this; }
        public Builder crmIngestOrigin(String value) { crmIngestOrigin = value; return this; }
        /** The workspace API key {@code <key_id>.<secret>}, sent as a bearer token. */
        public Builder apiKey(String value) { apiKey = value; return this; }
        /** The secret CRM ingest key, sent as a bearer token on the ingest routes. */
        public Builder ingestKey(String value) { ingestKey = value; return this; }
        /** The publishable CRM key, sent as the query parameter its security scheme names. */
        public Builder publishableKey(String value) { publishableKey = value; return this; }
        /** The workspace every workspace-scoped path is bound to; never a method argument. */
        public Builder workspaceId(String value) { workspaceId = value; return this; }
        public Builder exchange(HttpExchange value) { exchange = value; return this; }
        public Builder timeout(Duration value) {
            MsgmcpException.require(value != null && !value.isNegative() && !value.isZero());
            timeout = value;
            return this;
        }
        /** How many times a call the contract marks safe may be retried; see {@link RetryOptions}. */
        public Builder maxRetries(int value) { maxRetries = value; return this; }
        /** The deadline of a retried call from its first attempt; see {@link RetryOptions}. */
        public Builder totalTimeout(Duration value) {
            MsgmcpException.require(value != null);
            totalTimeout = value;
            return this;
        }
        /** Replaces the time source of the retry rule, for tests. */
        public Builder retryClock(RetryPolicy.Clock value) { clock = value; return this; }
        public ApiRuntime build() { return new ApiRuntime(this); }
    }

    /**
     * Performs one operation. {@code path} holds the path values in template order (without
     * workspace_id); {@code query} and {@code headers} are name/value pairs whose null values
     * are left out. Answers the decoded JSON tree, the bytes, or null for an empty answer.
     */
    public Object call(ApiOperation op, List<String> path, List<Object> query, List<Object> headers, Object body,
            String idempotencyKey) {
        String key = IdempotencyKeys.resolve(op.idempotency(), idempotencyKey);
        try {
            HttpExchange.Request request = prepare(op, path, query, headers, body, key);
            return RetryPolicy.drive(op, retry, timeout, clock,
                limit -> answer(op, exchange(request, op.maxResponseBytes(), limit)));
        } catch (MsgmcpException failure) {
            throw failure.withIdempotencyKey(key);
        }
    }

    private HttpExchange.Request prepare(ApiOperation op, List<String> path, List<Object> query, List<Object> headers,
            Object body, String key) {
        String origin = origins.get(op.origin());
        MsgmcpException.require(origin != null);
        Map<String, String> sent = new LinkedHashMap<>();
        sent.put("Accept", "application/json");
        sent.put("User-Agent", USER_AGENT);
        List<Object> pairs = new java.util.ArrayList<>(query);
        switch (op.credential()) {
            case "api_key" -> sent.put("Authorization", "Bearer " + require(apiKey));
            case "crm_ingest_key" -> sent.put("Authorization", "Bearer " + require(ingestKey));
            case "crm_publishable_key" -> { pairs.add(op.credentialQuery()); pairs.add(require(publishableKey)); }
            default -> throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
        }
        if (key != null) sent.put("Idempotency-Key", key);
        for (int i = 0; i + 1 < headers.size(); i += 2) {
            if (headers.get(i + 1) == null) continue;
            sent.put((String) headers.get(i), ApiRequests.visible(ApiRequests.text(headers.get(i + 1)), 1024));
        }
        byte[] bytes = null;
        if (body == null) MsgmcpException.require(!op.bodyRequired());
        else if ("multipart".equals(op.body()) || "binary".equals(op.body())) {
            @SuppressWarnings("unchecked") List<Multipart.Part> parts = (List<Multipart.Part>) body;
            Multipart.Encoded form = "binary".equals(op.body()) ? Multipart.binary(parts) : Multipart.encode(parts);
            sent.put("Content-Type", form.contentType());
            bytes = form.body();
        } else {
            MsgmcpException.require("json".equals(op.body()));
            sent.put("Content-Type", "application/json");
            bytes = JsonWriter.write(Wire.encode(body)).getBytes(StandardCharsets.UTF_8);
        }
        MsgmcpException.require(bytes == null || op.maxBodyBytes() == 0 || bytes.length <= op.maxBodyBytes());
        URI uri = URI.create(origin + ApiRequests.path(op.path(), workspaceId, path) + ApiRequests.query(pairs));
        return new HttpExchange.Request(op.method(), uri, Map.copyOf(sent), bytes);
    }

    private static String require(String credential) {
        MsgmcpException.require(credential != null);
        return credential;
    }

    private HttpExchange.Response exchange(HttpExchange.Request request, int cap, Duration limit) {
        if (Thread.currentThread().isInterrupted()) throw new MsgmcpException(MsgmcpException.Kind.ABORTED);
        try {
            HttpExchange.Response response = exchange.send(request, cap, limit);
            if (response == null) throw MsgmcpException.protocol("decode");
            return response;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MsgmcpException(MsgmcpException.Kind.ABORTED);
        } catch (MsgmcpException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new MsgmcpException(MsgmcpException.Kind.NETWORK);
        }
    }

    private Object answer(ApiOperation op, HttpExchange.Response response) {
        int status = response.status();
        byte[] body = response.body() == null ? new byte[0] : response.body();
        if (status >= 300 && status < 400) throw MsgmcpException.protocol(status, "redirect");
        if (body.length > op.maxResponseBytes()) throw MsgmcpException.protocol("response_too_large");
        if (response.header("content-encoding") != null) throw MsgmcpException.protocol("decode");
        String length = response.header("content-length");
        if (length != null && !length.equals(Integer.toString(body.length))) throw MsgmcpException.protocol("decode");
        String requestId = response.header("x-request-id");
        boolean json = ApiRequests.isJson(response.header("content-type"));
        if (status < 200 || status >= 300) {
            Object parsed = null;
            if (json) {
                try { parsed = JsonReader.parse(Transport.decode(body), op.maxDepth(), op.maxTokens()); }
                catch (MsgmcpException unreadable) { parsed = null; }
            }
            throw ErrorBodies.failure(status, parsed, requestId, response.header("retry-after"));
        }
        if ("empty".equals(op.result()) && status == 204) {
            if (body.length != 0) throw MsgmcpException.protocol("decode");
            return null;
        }
        if ("bytes".equals(op.result()) && op.declares(status) && !json) return body.clone();
        if (!json) throw MsgmcpException.protocol("decode");
        String raw = Transport.decode(body);
        Object parsed = JsonReader.parse(raw, op.maxDepth(), op.maxTokens());
        if (apiKey != null && raw.contains(apiKey) || ingestKey != null && raw.contains(ingestKey))
            throw MsgmcpException.protocol("decode");
        if (parsed instanceof Map<?, ?> map) PostApprovalPendingException.raiseIfHeld(status, map, requestId);
        if (!op.declares(status) || !"json".equals(op.result())) throw MsgmcpException.protocol("decode");
        return parsed;
    }
}
