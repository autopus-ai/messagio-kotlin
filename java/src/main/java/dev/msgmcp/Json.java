package dev.msgmcp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Strict bounded JSON codec, rejecting duplicate members and non-integral numbers. */
final class Json {
    private final String text;
    private int pos;
    private Json(String text) { this.text = text; }
    static Object parse(String text) {
        Json parser = new Json(text);
        Object value = parser.value(0);
        parser.space();
        if (parser.pos != text.length()) throw MsgmcpException.protocol();
        return value;
    }
    static String write(Object value) {
        if (value == null) return "null";
        if (value instanceof String s) {
            StringBuilder out = new StringBuilder("\"");
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '"' || c == '\\') out.append('\\').append(c);
                else if (c < 32) out.append(String.format("\\u%04x", (int)c));
                else out.append(c);
            }
            return out.append('"').toString();
        }
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        if (value instanceof List<?> list) return "[" + String.join(",", list.stream().map(Json::write).toList()) + "]";
        if (value instanceof Map<?, ?> map) {
            List<String> fields = new ArrayList<>();
            map.forEach((k, v) -> fields.add(write(k.toString()) + ":" + write(v)));
            return "{" + String.join(",", fields) + "}";
        }
        throw MsgmcpException.protocol();
    }
    private void space() { while (pos < text.length() && " \r\n\t".indexOf(text.charAt(pos)) >= 0) pos++; }
    private char take() { if (pos >= text.length()) throw MsgmcpException.protocol(); return text.charAt(pos++); }
    private Object value(int depth) {
        if (depth > 32) throw MsgmcpException.protocol();
        space();
        char c = take();
        if (c == '"') return string();
        if (c == '{') {
            Map<String, Object> map = new LinkedHashMap<>();
            space();
            if (peek('}')) return Collections.unmodifiableMap(map);
            do {
                space();
                if (take() != '"') throw MsgmcpException.protocol();
                String key = string();
                space();
                if (take() != ':' || map.containsKey(key)) throw MsgmcpException.protocol();
                map.put(key, value(depth + 1));
                space();
                if (peek('}')) return Collections.unmodifiableMap(map);
            } while (take() == ',');
            throw MsgmcpException.protocol();
        }
        if (c == '[') {
            List<Object> list = new ArrayList<>();
            space();
            if (peek(']')) return Collections.unmodifiableList(list);
            do {
                list.add(value(depth + 1)); space();
                if (peek(']')) return Collections.unmodifiableList(list);
            } while (take() == ',');
            throw MsgmcpException.protocol();
        }
        for (String literal : List.of("true", "false", "null")) {
            if (c == literal.charAt(0) && text.startsWith(literal.substring(1), pos)) {
                pos += literal.length() - 1;
                return literal.equals("null") ? null : literal.equals("true");
            }
        }
        int start = pos - 1;
        while (pos < text.length() && "0123456789.eE+-".indexOf(text.charAt(pos)) >= 0) pos++;
        String number = text.substring(start, pos);
        if (!number.matches("-?(0|[1-9][0-9]*)")) throw MsgmcpException.protocol();
        try { return Long.valueOf(number); } catch (NumberFormatException e) { throw MsgmcpException.protocol(); }
    }
    private boolean peek(char c) {
        if (pos < text.length() && text.charAt(pos) == c) { pos++; return true; }
        return false;
    }
    private String string() {
        StringBuilder out = new StringBuilder();
        for (;;) {
            char c = take();
            if (c == '"') {
                String s = out.toString();
                for (int i = 0; i < s.length(); i++) {
                    if (Character.isHighSurrogate(s.charAt(i))) {
                        if (++i == s.length() || !Character.isLowSurrogate(s.charAt(i))) throw MsgmcpException.protocol();
                    } else if (Character.isLowSurrogate(s.charAt(i))) throw MsgmcpException.protocol();
                }
                return s;
            }
            if (c < 32) throw MsgmcpException.protocol();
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
                        if (digit < 0) throw MsgmcpException.protocol();
                        code = code * 16 + digit;
                    }
                    out.append((char)code);
                }
                default -> throw MsgmcpException.protocol();
            }
        }
    }
    static Map<String, Object> object(Object value) {
        if (!(value instanceof Map<?, ?> map)) throw MsgmcpException.protocol();
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((k,v) -> result.put((String)k, v));
        return Collections.unmodifiableMap(result);
    }
    static String string(Map<String, Object> map, String key) {
        if (!(map.get(key) instanceof String s)) throw MsgmcpException.protocol();
        return s;
    }
    static long number(Map<String, Object> map, String key) {
        if (!(map.get(key) instanceof Long n) || n < 0) throw MsgmcpException.protocol();
        return n;
    }
    static long signedNumber(Map<String, Object> map, String key) {
        if (!(map.get(key) instanceof Long n)) throw MsgmcpException.protocol();
        return n;
    }
}
