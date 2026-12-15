package dev.msgmcp;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * The HTTP exchange the runtime core performs per attempt. The default sends with
 * {@link java.net.http.HttpClient} and never follows a redirect; a test or a caller with its
 * own networking can supply another. An implementation answers exactly what the server sent:
 * the core, not the exchange, decides what is a failure and whether to ask again.
 */
public interface HttpExchange {
    /** One request: method, absolute URI, header values by name and the body (null for none). */
    record Request(String method, URI uri, Map<String, String> headers, byte[] body) {}

    /** One answer: status, header values by name (compared case-insensitively) and the body bytes. */
    record Response(int status, Map<String, String> headers, byte[] body) {
        /** The value of a header, matching its name case-insensitively, or null. */
        public String header(String name) {
            for (Map.Entry<String, String> entry : headers.entrySet())
                if (entry.getKey().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) return entry.getValue();
            return null;
        }
    }

    /**
     * Sends the request once. An implementation stops reading after {@code maxBodyBytes} and may
     * throw a protocol failure; an I/O failure is reported as {@link IOException}.
     */
    Response send(Request request, int maxBodyBytes) throws IOException, InterruptedException;

    /**
     * Sends one attempt, which should end within {@code timeout}: it can be shorter than the client's
     * timeout when a retried call nears its deadline. An exchange that does not override this may run
     * its attempt longer; a new attempt still starts only inside the deadline.
     */
    default Response send(Request request, int maxBodyBytes, Duration timeout) throws IOException, InterruptedException {
        return send(request, maxBodyBytes);
    }

    /** The default exchange: no redirects, a ten-second connect timeout and the given total timeout. */
    static HttpExchange standard(Duration timeout) { return new StandardExchange(timeout); }
}
