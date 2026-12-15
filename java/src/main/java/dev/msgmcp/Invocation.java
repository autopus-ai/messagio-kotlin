package dev.msgmcp;

import java.util.Map;

/**
 * One operation call as JSON arguments: path values and query values by wire name, the JSON body
 * (or {@code {"multipart":[...]}}) and the Idempotency-Key. The generated {@code invoke} methods
 * decode these into the typed method's parameters, so a dynamic call takes the same path as a
 * typed one.
 */
public record Invocation(Map<String, Object> path, Map<String, Object> query, Object body, String idempotencyKey) {
    public Invocation {
        path = path == null ? Map.of() : path;
        query = query == null ? Map.of() : query;
    }
}
