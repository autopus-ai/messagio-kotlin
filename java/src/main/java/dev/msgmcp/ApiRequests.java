package dev.msgmcp;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/** Request building for the runtime core: path escaping, the query string and media types. */
final class ApiRequests {
    private ApiRequests() {}

    static String visible(String value, int max) {
        MsgmcpException.require(value != null && value.length() <= max && value.matches("[!-~]+"));
        return value;
    }

    /** A path value: non-empty, bounded and free of control characters; escaped when placed. */
    static String segment(String value) {
        MsgmcpException.require(value != null && !value.isEmpty() && value.length() <= 1024
            && value.chars().noneMatch(c -> c < 32 || c == 127));
        return value;
    }

    /**
     * Percent-encodes every UTF-8 byte outside {@code A-Z a-z 0-9 - . _ ~}, so a value can never
     * add a path segment, a query or a fragment.
     */
    static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-' || c == '.' || c == '_' || c == '~')
                out.append((char) c);
            else out.append('%').append(String.format(Locale.ROOT, "%02X", c));
        }
        return out.toString();
    }

    /** Fills the template: {workspace_id} from the client, every other placeholder in order. */
    static String path(String template, String workspaceId, List<String> values) {
        StringBuilder out = new StringBuilder();
        Iterator<String> next = values.iterator();
        int at = 0;
        while (true) {
            int open = template.indexOf('{', at);
            if (open < 0) break;
            int close = template.indexOf('}', open);
            out.append(template, at, open);
            String name = template.substring(open + 1, close);
            String value;
            if (name.equals("workspace_id")) value = workspaceId;
            else {
                MsgmcpException.require(next.hasNext());
                value = next.next();
            }
            MsgmcpException.require(value != null);
            String checked = segment(value);
            MsgmcpException.require(!checked.equals(".") && !checked.equals(".."));
            out.append(escape(checked));
            at = close + 1;
        }
        MsgmcpException.require(!next.hasNext());
        return out.append(template.substring(at)).toString();
    }

    /** The query string of name/value pairs; a null value leaves its parameter out. */
    static String query(List<Object> pairs) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i + 1 < pairs.size(); i += 2) {
            Object value = pairs.get(i + 1);
            if (value == null) continue;
            out.append(out.length() == 0 ? '?' : '&').append(escape((String) pairs.get(i))).append('=').append(escape(text(value)));
        }
        return out.toString();
    }

    /** The wire text of a scalar parameter value. */
    static String text(Object value) {
        if (value instanceof String s) return s;
        if (value instanceof Long || value instanceof Integer || value instanceof Boolean) return value.toString();
        if (value instanceof BigDecimal number) return number.toPlainString();
        throw new MsgmcpException(MsgmcpException.Kind.VALIDATION);
    }

    static boolean isJson(String contentType) {
        if (contentType == null) return false;
        String media = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return media.equals("application/json");
    }
}
