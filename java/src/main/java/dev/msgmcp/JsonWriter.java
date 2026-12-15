package dev.msgmcp;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The canonical request encoder: compact, members in the caller's order, and no object with two
 * keys that differ only by case (the send gate refuses those as send_body_noncanonical, so the
 * SDK refuses them first and sends nothing).
 */
final class JsonWriter {
    private JsonWriter() {}

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        append(out, value);
        return out.toString();
    }

    private static void append(StringBuilder out, Object value) {
        if (value == null) out.append("null");
        else if (value instanceof String text) string(out, text);
        else if (value instanceof Boolean || value instanceof Long) out.append(value);
        else if (value instanceof BigDecimal number) out.append(number.toString());
        else if (value instanceof List<?> rows) {
            out.append('[');
            for (int i = 0; i < rows.size(); i++) {
                if (i > 0) out.append(',');
                append(out, rows.get(i));
            }
            out.append(']');
        } else if (value instanceof Map<?, ?> map) {
            Set<String> folded = new HashSet<>();
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = (String) entry.getKey();
                MsgmcpException.require(folded.add(key.toLowerCase(Locale.ROOT)));
                if (!first) out.append(',');
                first = false;
                string(out, key);
                out.append(':');
                append(out, entry.getValue());
            }
            out.append('}');
        } else throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
    }

    private static void string(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 32) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        out.append('"');
    }
}
