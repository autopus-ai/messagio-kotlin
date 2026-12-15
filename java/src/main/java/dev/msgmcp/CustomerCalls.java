package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Glue between {@link MsgmcpClient}'s hand-written inputs and results and the generated
 * operations it delegates to. A body the hand-written validation built must survive the
 * contract model unchanged, so the client can never send a member the contract does not declare.
 */
final class CustomerCalls {
    private CustomerCalls() {}

    /** Decodes a validated request body into its contract model, refusing any lossy member. */
    static <T> T body(byte[] json, Function<Object, T> decode) {
        Object parsed = Json.parse(new String(json, StandardCharsets.UTF_8));
        T model;
        try {
            model = decode.apply(parsed);
        } catch (MsgmcpException undeclared) {
            throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
        }
        MsgmcpException.require(Objects.equals(Wire.encode(model), parsed));
        return model;
    }

    /** The JSON object of a generated result, as the hand-written result checks read it. */
    static Map<String, Object> map(Object result) {
        return Json.object(Wire.encode(result));
    }

    static Long number(String value) {
        return value == null ? null : Long.valueOf(value);
    }
}
