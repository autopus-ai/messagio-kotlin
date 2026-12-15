package dev.msgmcp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The default exchange over java.net.http: no redirects, bounded body, interruptible. */
final class StandardExchange implements HttpExchange {
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(10)).build();
    private final Duration timeout;

    StandardExchange(Duration timeout) { this.timeout = timeout; }

    @Override public Response send(Request request, int maxBodyBytes) throws IOException, InterruptedException {
        return send(request, maxBodyBytes, timeout);
    }

    @Override public Response send(Request request, int maxBodyBytes, Duration limit) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(request.uri()).timeout(limit);
        request.headers().forEach(builder::header);
        builder.method(request.method(), request.body() == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofByteArray(request.body()));
        CompletableFuture<HttpResponse<byte[]>> pending = http.sendAsync(builder.build(), ignored -> new BoundedBody(maxBodyBytes));
        try {
            HttpResponse<byte[]> response = pending.get(limit.toMillis(), TimeUnit.MILLISECONDS);
            Map<String, String> headers = new LinkedHashMap<>();
            response.headers().map().forEach((name, values) -> { if (!values.isEmpty()) headers.put(name, values.get(0)); });
            return new Response(response.statusCode(), headers, response.body());
        } catch (ExecutionException e) {
            if (e.getCause() instanceof MsgmcpException failure) throw failure;
            throw new IOException("exchange failed");
        } catch (TimeoutException e) {
            throw new IOException("exchange timed out");
        } finally {
            pending.cancel(true);
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;
        BoundedBody(int limit) { this.limit = limit; }
        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public void onSubscribe(Flow.Subscription s) { subscription = s; s.request(1); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > limit - out.size()) {
                    subscription.cancel();
                    result.completeExceptionally(MsgmcpException.protocol("response_too_large"));
                    return;
                }
                byte[] bytes = new byte[buffer.remaining()];
                buffer.get(bytes);
                out.writeBytes(bytes);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error) { result.completeExceptionally(error); }
        @Override public void onComplete() { result.complete(out.toByteArray()); }
    }
}
