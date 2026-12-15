package dev.msgmcp;

import java.util.List;

/**
 * The base of every generated family API. It only hands calls to the {@link ApiRuntime}; the
 * generated subclasses declare the operations and decode their answers.
 */
public abstract class ApiBase {
    private final ApiRuntime runtime;

    protected ApiBase(ApiRuntime runtime) {
        MsgmcpException.require(runtime != null);
        this.runtime = runtime;
    }

    protected final Object call(ApiOperation op, List<String> path, List<Object> query, List<Object> headers,
            Object body, String idempotencyKey) {
        return runtime.call(op, path, query, headers, body, idempotencyKey);
    }

    /**
     * Calls the operation named by its generated method name with JSON arguments and answers
     * the typed result (a model, a list, bytes, or null). An unknown name is a validation failure.
     */
    public Object invoke(String method, Invocation invocation) {
        throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
    }
}
