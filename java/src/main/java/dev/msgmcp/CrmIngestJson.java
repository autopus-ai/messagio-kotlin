package dev.msgmcp;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

/**
 * Compact JSON in the same byte form as JavaScript's JSON.stringify. The contract measures
 * properties, context and batch bodies in UTF-8 bytes of exactly that form, and an identity
 * token's claims must be byte-identical to every other SDK's, so the shared Json writer (which
 * escapes control characters differently) is not used for ingest bodies.
 */
final class CrmIngestJson {
    private CrmIngestJson() {}

    static boolean finite(Object value) {
        if (value instanceof Double d) return Double.isFinite(d);
        if (value instanceof Float f) return Float.isFinite(f);
        return value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte
            || value instanceof BigInteger || value instanceof BigDecimal;
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        if (value == null) out.append("null");
        else if (value instanceof String s) string(s, out);
        else if (value instanceof Boolean b) out.append(b);
        else if (value instanceof Double || value instanceof Float) number(((Number) value).doubleValue(), out);
        else if (value instanceof BigDecimal d) out.append(d.stripTrailingZeros().toString());
        else if (finite(value)) out.append(value);
        else if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) { if (i > 0) out.append(','); write(list.get(i), out); }
            out.append(']');
        } else if (value instanceof Map<?, ?> map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!(e.getKey() instanceof String key)) throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
                if (!first) out.append(',');
                first = false;
                string(key, out); out.append(':'); write(e.getValue(), out);
            }
            out.append('}');
        } else throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
    }

    // An integral double prints without a fraction, as JavaScript does; a non-finite one has no
    // JSON form and is refused, which validation reports before any body is written.
    private static void number(double d, StringBuilder out) {
        if (!Double.isFinite(d)) throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
        if (d == Math.rint(d) && Math.abs(d) < 1e15) out.append((long) d);
        else out.append(d);
    }

    private static void string(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }
}
