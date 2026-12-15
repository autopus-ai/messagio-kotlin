package dev.msgmcp;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The runtime core's strict JSON decoder. Objects become unmodifiable insertion-ordered maps,
 * arrays unmodifiable lists, integers {@link Long} and other numbers {@link BigDecimal}. A
 * duplicated key, a container deeper than the depth cap (an object or array counts one) or more
 * values than the token cap is refused with its own detail, never resolved silently.
 */
final class JsonReader {
    private final String text;
    private final int maxDepth;
    private final long maxTokens;
    private long tokens;
    private int pos;

    private JsonReader(String text, int maxDepth, long maxTokens) {
        this.text = text;
        this.maxDepth = maxDepth;
        this.maxTokens = maxTokens;
    }

    static Object parse(String text, int maxDepth, long maxTokens) {
        JsonReader reader = new JsonReader(text, maxDepth, maxTokens);
        Object value = reader.value(0);
        reader.space();
        if (reader.pos != text.length()) throw fail();
        return value;
    }

    private static MsgmcpException fail() { return MsgmcpException.protocol("decode"); }

    private void space() { while (pos < text.length() && " \r\n\t".indexOf(text.charAt(pos)) >= 0) pos++; }

    private char take() { if (pos >= text.length()) throw fail(); return text.charAt(pos++); }

    private boolean peek(char c) {
        if (pos < text.length() && text.charAt(pos) == c) { pos++; return true; }
        return false;
    }

    private Object value(int depth) {
        if (++tokens > maxTokens) throw MsgmcpException.protocol("token_limit");
        space();
        char c = take();
        if (c == '"') return string();
        if (c == '{' || c == '[') {
            if (depth + 1 > maxDepth) throw MsgmcpException.protocol("depth_exceeded");
            return c == '{' ? object(depth + 1) : array(depth + 1);
        }
        for (String literal : List.of("true", "false", "null")) {
            if (c == literal.charAt(0) && text.startsWith(literal.substring(1), pos)) {
                pos += literal.length() - 1;
                return literal.equals("null") ? null : Boolean.valueOf(literal.equals("true"));
            }
        }
        return number(pos - 1);
    }

    private Map<String, Object> object(int depth) {
        Map<String, Object> map = new LinkedHashMap<>();
        space();
        if (peek('}')) return Collections.unmodifiableMap(map);
        do {
            space();
            if (take() != '"') throw fail();
            String key = string();
            space();
            if (take() != ':') throw fail();
            if (map.containsKey(key)) throw MsgmcpException.protocol("duplicate_key");
            map.put(key, value(depth));
            space();
            if (peek('}')) return Collections.unmodifiableMap(map);
        } while (take() == ',');
        throw fail();
    }

    private List<Object> array(int depth) {
        List<Object> list = new ArrayList<>();
        space();
        if (peek(']')) return Collections.unmodifiableList(list);
        do {
            list.add(value(depth));
            space();
            if (peek(']')) return Collections.unmodifiableList(list);
        } while (take() == ',');
        throw fail();
    }

    private Object number(int start) {
        while (pos < text.length() && "0123456789.eE+-".indexOf(text.charAt(pos)) >= 0) pos++;
        String number = text.substring(start, pos);
        if (!number.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?") || number.length() > 64) throw fail();
        if (number.matches("-?(0|[1-9][0-9]*)")) {
            try { return Long.valueOf(number); } catch (NumberFormatException e) { /* beyond long: decimal */ }
        }
        try { return new BigDecimal(number); } catch (NumberFormatException e) { throw fail(); }
    }

    private String string() {
        StringBuilder out = new StringBuilder();
        for (;;) {
            char c = take();
            if (c == '"') return checked(out.toString());
            if (c < 32) throw fail();
            if (c != '\\') { out.append(c); continue; }
            char escaped = take();
            switch (escaped) {
                case '"', '\\', '/' -> out.append(escaped);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    int code = 0;
                    for (int i = 0; i < 4; i++) {
                        int digit = Character.digit(take(), 16);
                        if (digit < 0) throw fail();
                        code = code * 16 + digit;
                    }
                    out.append((char) code);
                }
                default -> throw fail();
            }
        }
    }

    private static String checked(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isHighSurrogate(s.charAt(i))) {
                if (++i == s.length() || !Character.isLowSurrogate(s.charAt(i))) throw fail();
            } else if (Character.isLowSurrogate(s.charAt(i))) throw fail();
        }
        return s;
    }
}
