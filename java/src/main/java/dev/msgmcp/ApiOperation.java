package dev.msgmcp;

import dev.msgmcp.sdk.generated.Defaults;
import java.util.List;

/**
 * What the generated code declares about one operation, as the contract states it.
 *
 * @param id               the operationId, {@code <family>.<name>}
 * @param method           the HTTP method
 * @param path             the path template; {@code {workspace_id}} is bound by the client
 * @param origin           {@code public}, {@code p5} or {@code crm_ingest}
 * @param credential       {@code api_key}, {@code crm_ingest_key} or {@code crm_publishable_key}
 * @param credentialQuery  the query parameter carrying a publishable key, or null
 * @param idempotency      {@code required} (the caller supplies Idempotency-Key, 1-128), {@code optional}
 *                         (1-256; a null key is generated per call) or {@code none}
 * @param body             {@code json}, {@code multipart}, or null when the operation takes none
 * @param bodyRequired     whether the body must be present
 * @param result           {@code json}, {@code bytes} or {@code empty}
 * @param statuses         the declared success statuses ({@code 2XX} for any)
 * @param maxBodyBytes     the request body cap (0: no declared cap)
 * @param maxResponseBytes the response body cap
 * @param maxDepth         the response JSON depth cap
 * @param maxTokens        the response JSON value cap
 * @param retry            the contract's {@code x-msgmcp-retry}: {@code safe}, {@code keyed} or {@code never}
 */
public record ApiOperation(String id, String method, String path, String origin, String credential,
        String credentialQuery, String idempotency, String body, boolean bodyRequired, String result,
        List<String> statuses, long maxBodyBytes, int maxResponseBytes, int maxDepth, long maxTokens, String retry) {
    /** The default caps when the contract declares none. */
    public static final int DEFAULT_RESPONSE_BYTES = Defaults.RESPONSE_BYTES;
    public static final int DEFAULT_DEPTH = Defaults.DEPTH;

    public ApiOperation {
        statuses = List.copyOf(statuses);
        retry = retry == null ? "never" : retry;
    }

    /** An operation with the retry class never. */
    public ApiOperation(String id, String method, String path, String origin, String credential,
            String credentialQuery, String idempotency, String body, boolean bodyRequired, String result,
            List<String> statuses, long maxBodyBytes, int maxResponseBytes, int maxDepth, long maxTokens) {
        this(id, method, path, origin, credential, credentialQuery, idempotency, body, bodyRequired, result,
                statuses, maxBodyBytes, maxResponseBytes, maxDepth, maxTokens, "never");
    }

    boolean declares(int status) {
        return statuses.contains(Integer.toString(status)) || status / 100 == 2 && statuses.contains("2XX");
    }
}
