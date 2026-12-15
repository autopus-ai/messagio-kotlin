package dev.msgmcp;

import dev.msgmcp.sdk.generated.Defaults;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

final class Transport {
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(10)).build();
    private final String key;
    private final int seconds;
    Transport(String key) { this(key, false); }
    Transport(String key, boolean oauth) {
        if (!oauth) MsgmcpException.require(key != null && key.length() <= 249 && key.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"));
        this.key = key; this.seconds = oauth ? 10 : Defaults.TIMEOUT_SECONDS;
    }
    private Transport(String key, int seconds) { this.key = key; this.seconds = seconds; }
    /** A member session credential has no API-key shape; it is still sent as a bearer token. */
    static Transport session(String token) {
        Inputs.visible(token, 4096);
        return new Transport(token, Defaults.TIMEOUT_SECONDS);
    }
    /** A declared 204 route: accepts an empty, unframed response only and returns no value. */
    void noContent(String url, String method, byte[] body, String idempotency) {
        HttpResponse<byte[]> response = request(url, method, body, idempotency, "application/json", 65536);
        if (response.statusCode() != 204) throw new MsgmcpException(MsgmcpException.Kind.HTTP, response.statusCode());
        if (response.body().length != 0 || response.headers().firstValue("content-type").isPresent()) throw MsgmcpException.protocol();
    }
    static String origin(String value) {
        try {
            URI u = URI.create(value);
            MsgmcpException.require(u.getHost() != null && u.getUserInfo() == null && u.getQuery() == null
                && u.getFragment() == null && (u.getPath().isEmpty() || u.getPath().equals("/"))
                && (u.getPort() == -1 || u.getPort() > 0 && u.getPort() <= 65535)
                && (u.getScheme().equals("https") || u.getScheme().equals("http")
                    && List.of("localhost", "127.0.0.1", "[::1]").contains(u.getHost())));
            return u.getScheme() + "://" + u.getRawAuthority();
        } catch (RuntimeException e) { throw new MsgmcpException(MsgmcpException.Kind.VALIDATION); }
    }
    record JsonResponse(int status, Map<String,Object> body) {}
    Map<String, Object> json(String url, String method, byte[] body, String idempotency, String contentType, int... statuses) {
        return jsonResponse(url, method, body, idempotency, contentType, statuses).body();
    }
    JsonResponse jsonResponse(String url, String method, byte[] body, String idempotency, String contentType, int... statuses) {
        HttpResponse<byte[]> response = request(url, method, body, idempotency, contentType, 65536);
        if (!response.headers().firstValue("content-type").orElse("").equals("application/json")) throw MsgmcpException.protocol();
        String raw = decode(response.body());
        Map<String, Object> result = Json.object(Json.parse(raw));
        if (raw.contains(key) || Json.write(result).contains(key)) throw MsgmcpException.protocol();
        String requestId = response.headers().firstValue("x-request-id").orElse(null);
        PostApprovalPendingException.raiseIfHeld(response.statusCode(), result, requestId);
        for (int status : statuses) if (response.statusCode() == status) return new JsonResponse(status, result);
        // Every envelope the product uses (nested, flat, gate string) keeps its bounded code,
        // request id and reason; the message and the rest of the body are dropped.
        throw ErrorBodies.failure(response.statusCode(), result, requestId,
            response.headers().firstValue("retry-after").orElse(null));
    }
    /**
     * A route whose declared projection is a top-level JSON array. The framing, credential and
     * status checks are the object path's; only the document shape differs.
     */
    List<Object> jsonArray(String url, String method, byte[] body, int... statuses) {
        HttpResponse<byte[]> response = request(url, method, body, null,
            body == null ? null : "application/json", 65536);
        if (!response.headers().firstValue("content-type").orElse("").equals("application/json")) throw MsgmcpException.protocol();
        String raw = decode(response.body());
        Object parsed = Json.parse(raw);
        if (!(parsed instanceof List<?> rows)) throw MsgmcpException.protocol();
        List<Object> result = List.copyOf(rows);
        if (raw.contains(key) || Json.write(result).contains(key)) throw MsgmcpException.protocol();
        for (int status : statuses) if (response.statusCode() == status) return result;
        throw new MsgmcpException(MsgmcpException.Kind.HTTP, response.statusCode());
    }
    HttpResponse<byte[]> request(String url, String method, byte[] body, String idempotency, String contentType, int limit) {
        if (Thread.currentThread().isInterrupted()) throw new MsgmcpException(MsgmcpException.Kind.ABORTED);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(seconds))
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            // The generated runtime's constant, so both paths name the same SDK and version.
            .header("User-Agent", ApiRuntime.USER_AGENT);
        if (key != null) builder.header("Authorization", "Bearer " + key);
        if (idempotency != null) { Inputs.visible(idempotency, 128); builder.header("Idempotency-Key", idempotency); }
        if (body != null) builder.header("Content-Type", contentType);
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
        CompletableFuture<HttpResponse<byte[]>> pending = http.sendAsync(builder.build(), ignored -> new BoundedBody(limit));
        try {
            HttpResponse<byte[]> response = pending.get(seconds, TimeUnit.SECONDS);
            int status = response.statusCode();
            if (status >= 300 && status < 400 || response.headers().firstValue("content-encoding").isPresent()) throw MsgmcpException.protocol();
            String length = response.headers().firstValue("content-length").orElse(null);
            if (length != null && !length.equals(Integer.toString(response.body().length))) throw MsgmcpException.protocol();
            return response;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); throw new MsgmcpException(MsgmcpException.Kind.ABORTED);
        } catch (MsgmcpException e) { throw e; }
        catch (Exception e) {
            if (e.getCause() instanceof MsgmcpException failure) throw failure;
            throw new MsgmcpException(MsgmcpException.Kind.NETWORK);
        } finally { pending.cancel(true); }
    }
    void rejectCredential(String value) {
        if (key != null && value.contains(key)) throw MsgmcpException.protocol();
    }
    static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) { throw MsgmcpException.protocol(); }
    }
    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;
        BoundedBody(int limit) { this.limit = limit; }
        public CompletionStage<byte[]> getBody() { return result; }
        public void onSubscribe(Flow.Subscription s) { subscription = s; s.request(1); }
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > limit - out.size()) {
                    subscription.cancel(); result.completeExceptionally(MsgmcpException.protocol()); return;
                }
                byte[] bytes = new byte[buffer.remaining()]; buffer.get(bytes); out.writeBytes(bytes);
            }
            subscription.request(1);
        }
        public void onError(Throwable error) { result.completeExceptionally(error); }
        public void onComplete() { result.complete(out.toByteArray()); }
    }
}
