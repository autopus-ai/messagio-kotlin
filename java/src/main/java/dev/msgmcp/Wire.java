package dev.msgmcp;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * JSON codec helpers of the runtime core, used by the generated models and operations. Decoding
 * is strict about what the contract declares: a value of the wrong JSON type, a value outside a
 * declared enum or union, or a missing required member is a protocol failure with detail
 * {@code decode}. Members an answer adds beyond the declared ones are ignored, so a newer server
 * can extend a response without breaking a deployed client.
 */
public final class Wire {
    private Wire() {}

    static MsgmcpException decodeFailure() { return MsgmcpException.protocol("decode"); }

    /** The validation failure an unknown operation or a malformed argument raises. */
    public static MsgmcpException invalid() { return new MsgmcpException(MsgmcpException.Kind.VALIDATION); }

    /** Parses one JSON document with the core's strict decoder (depth cap 64). */
    public static Object parse(String text) { return JsonReader.parse(text, 64, Long.MAX_VALUE); }

    /** Writes a JSON value compactly; see {@link #encode(Object)} for the accepted values. */
    public static String write(Object value) { return JsonWriter.write(encode(value)); }

    public static Map<?, ?> object(Object value) {
        if (value instanceof Map<?, ?> map) return map;
        throw decodeFailure();
    }

    /** An object whose schema is closed (additionalProperties false): any other member is refused. */
    public static Map<?, ?> closed(Object value, String... members) {
        Map<?, ?> map = object(value);
        java.util.Set<String> declared = java.util.Set.of(members);
        for (Object key : map.keySet()) if (!declared.contains(key)) throw decodeFailure();
        return map;
    }

    public static String string(Object value) {
        if (value instanceof String text) return text;
        throw decodeFailure();
    }

    public static Long integer(Object value) {
        if (value instanceof Long number) return number;
        if (value instanceof Integer number) return number.longValue();
        throw decodeFailure();
    }

    public static BigDecimal number(Object value) {
        if (value instanceof BigDecimal number) return number;
        if (value instanceof Long || value instanceof Integer) return BigDecimal.valueOf(((Number) value).longValue());
        throw decodeFailure();
    }

    public static Boolean bool(Object value) {
        if (value instanceof Boolean flag) return flag;
        throw decodeFailure();
    }

    /** A JSON null, the only value of a null-typed member. */
    public static Object nothing(Object value) {
        if (value == null) return null;
        throw decodeFailure();
    }

    /** One of a declared enum's values; any other value is a decode failure. */
    public static <T> T member(T value, List<T> allowed) {
        if (allowed.contains(value)) return value;
        throw decodeFailure();
    }

    /**
     * A union-typed value, kept as the raw tree: it must decode as at least one declared member,
     * tried in order.
     */
    public static Object anyOf(Object value, List<Function<Object, ?>> members) {
        for (Function<Object, ?> member : members) {
            try {
                member.apply(value);
                return any(value);
            } catch (MsgmcpException mismatch) {
                // Not this member; try the next one.
            }
        }
        throw decodeFailure();
    }

    /** Any JSON value, kept as the raw tree (an opaque member). */
    public static Object any(Object value) {
        return value instanceof JsonModel model ? encode(model) : value;
    }

    /** A constant: the value must equal the declared one. */
    public static <T> T literal(Object value, T expected) {
        Object same = value instanceof Integer number ? Long.valueOf(number) : value;
        if (expected instanceof BigDecimal decimal && (same instanceof BigDecimal || same instanceof Long)
            && decimal.compareTo(number(same)) == 0) return expected;
        if (expected.equals(same)) return expected;
        throw decodeFailure();
    }

    public static <T> T nullable(Object value, Function<Object, T> decode) {
        return value == null ? null : decode.apply(value);
    }

    public static <T> List<T> list(Object value, Function<Object, T> item) {
        if (!(value instanceof List<?> rows)) throw decodeFailure();
        List<T> out = new ArrayList<>(rows.size());
        for (Object row : rows) out.add(item.apply(row));
        return Collections.unmodifiableList(out);
    }

    public static <T> Map<String, T> map(Object value, Function<Object, T> item) {
        Map<String, T> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : object(value).entrySet()) out.put((String) entry.getKey(), item.apply(entry.getValue()));
        return Collections.unmodifiableMap(out);
    }

    /** A required, non-null member. */
    public static <T> T required(Map<?, ?> object, String key, Function<Object, T> decode) {
        Object value = object.get(key);
        if (value == null) throw decodeFailure();
        return decode.apply(value);
    }

    /** A required member that may be JSON null. */
    public static <T> T requiredNullable(Map<?, ?> object, String key, Function<Object, T> decode) {
        if (!object.containsKey(key)) throw decodeFailure();
        return nullable(object.get(key), decode);
    }

    /** An optional member: absent reads as null; a stated null is refused (the schema forbids it). */
    public static <T> T optional(Map<?, ?> object, String key, Function<Object, T> decode) {
        if (object.containsKey(key) && object.get(key) == null) throw decodeFailure();
        return nullable(object.get(key), decode);
    }

    /** An optional member that may be JSON null: absent or null reads as null. */
    public static <T> T optionalNullable(Map<?, ?> object, String key, Function<Object, T> decode) {
        return nullable(object.get(key), decode);
    }

    /** Starts the wire form of a model. */
    public static Fields fields() { return new Fields(); }

    /** Builds one JSON object in declaration order. */
    public static final class Fields {
        private final Map<String, Object> out = new LinkedHashMap<>();
        private Fields() {}
        /** A required member: a null value is refused before anything is sent. */
        public Fields required(String key, Object value) {
            MsgmcpException.require(value != null);
            out.put(key, encode(value));
            return this;
        }
        public Fields requiredNullable(String key, Object value) {
            out.put(key, encode(value));
            return this;
        }
        /** An optional member: null leaves it out. */
        public Fields optional(String key, Object value) {
            if (value != null) out.put(key, encode(value));
            return this;
        }
        public Map<String, Object> json() { return Collections.unmodifiableMap(new LinkedHashMap<>(out)); }
    }

    /**
     * The JSON tree of a value: models by their {@link JsonModel#toJson()}, lists, maps with
     * string keys, strings, integers, decimals, booleans and null. Anything else is refused.
     */
    public static Object encode(Object value) {
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof Long
            || value instanceof BigDecimal) return value;
        if (value instanceof Integer number) return number.longValue();
        if (value instanceof JsonModel model) return encode(model.toJson());
        if (value instanceof List<?> rows) {
            List<Object> out = new ArrayList<>(rows.size());
            for (Object row : rows) out.add(encode(row));
            return Collections.unmodifiableList(out);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                MsgmcpException.require(entry.getKey() instanceof String);
                out.put((String) entry.getKey(), encode(entry.getValue()));
            }
            return Collections.unmodifiableMap(out);
        }
        throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
    }
}
