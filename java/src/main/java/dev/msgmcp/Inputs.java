package dev.msgmcp;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.Models.*;

final class Inputs {
    static final List<String> STATES = List.of("accepted", "dispatching", "provider_accepted", "sent", "delivered", "failed", "delivery_unknown");
    static boolean quoteProduct(String value) { return "message.sms".equals(value) || "message.lms".equals(value); }
    static void visible(String value, int max) {
        MsgmcpException.require(value != null && value.length() <= max && value.matches("[!-~]+"));
    }
    static String encode(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    static String segment(String s) {
        visible(s, 128);
        MsgmcpException.require(!s.equals(".") && !s.equals("..") && !s.matches(".*[\\\\/?#%].*"));
        return encode(s);
    }
    static void bytes(String s, int max, boolean required) {
        MsgmcpException.require(s != null && (!required || !s.isEmpty()) && s.getBytes(StandardCharsets.UTF_8).length <= max);
        for (int i = 0; i < s.length(); i++) {
            if (Character.isHighSurrogate(s.charAt(i))) {
                MsgmcpException.require(++i < s.length() && Character.isLowSurrogate(s.charAt(i)));
            } else MsgmcpException.require(!Character.isLowSurrogate(s.charAt(i)));
        }
    }
    private static void variables(Map<String,String> variables) {
        MsgmcpException.require(variables.size() <= 16);
        variables.forEach((key, value) -> {
            MsgmcpException.require(key.matches("[A-Za-z][A-Za-z0-9_]{0,31}")); bytes(value, 512, false);
        });
    }
    // The shared half of both addressing forms. The addressing itself is written by the caller
    // of this helper, because the two forms are different requests.
    private static Map<String,Object> shared(MessageRequest c) {
        MsgmcpException.require(c != null);
        bytes(c.senderId(), 128, true);
        // A composition is one of the four request types; the Kakao and RCS channels are
        // reporting axes the store holds, never a customer composition this client can send.
        MsgmcpException.require(c.classification() != null && c.mode() != null && c.requestedType() != null
            && List.of(MessageType.SMS, MessageType.LMS, MessageType.MMS, MessageType.AUTO)
                .contains(c.requestedType()));
        bytes(c.body(), 2000, true);
        Map<String,Object> map = new LinkedHashMap<>();
        map.put("sender_id", c.senderId());
        return map;
    }
    private static byte[] finish(Map<String,Object> map, MessageRequest c) {
        map.put("classification", c.classification().name()); map.put("mode", c.mode().name());
        map.put("requested_type", c.requestedType().name()); map.put("body", c.body());
        AdvertisingResults.wire(c.classification(), c.advertising(), map);
        if (c.title() != null) { bytes(c.title(), 64, false); map.put("title", c.title()); }
        if (c.assetId() != null) {
            visible(c.assetId(), 128);
            MsgmcpException.require(c.requestedType() == MessageType.MMS || c.requestedType() == MessageType.AUTO);
            map.put("media", List.of(Map.of("asset_id", c.assetId())));
        } else MsgmcpException.require(c.requestedType() != MessageType.MMS);
        byte[] result = Json.write(map).getBytes(StandardCharsets.UTF_8);
        MsgmcpException.require(result.length <= 16384);
        return result;
    }
    static byte[] composition(Composition c) {
        Map<String,Object> map = shared(c);
        MsgmcpException.require(c.recipient() != null && c.recipient().matches("\\+[1-9][0-9]{7,14}"));
        map.put("recipient", c.recipient());
        variables(c.variables());
        if (!c.variables().isEmpty()) map.put("variables", c.variables());
        return finish(map, c);
    }
    // A group carries one to a hundred distinct recipients that each own their variables. There
    // is no shared recipient and no shared variable set: the group record declares neither.
    static byte[] group(GroupComposition c) {
        Map<String,Object> map = shared(c);
        List<RecipientVariables> recipients = c.recipients();
        MsgmcpException.require(!recipients.isEmpty() && recipients.size() <= 100);
        List<Map<String,Object>> entries = new ArrayList<>(recipients.size());
        Set<String> seen = new HashSet<>(recipients.size());
        for (RecipientVariables entry : recipients) {
            MsgmcpException.require(entry != null && entry.recipient() != null
                && entry.recipient().matches("\\+[1-9][0-9]{7,14}") && seen.add(entry.recipient()));
            variables(entry.variables());
            Map<String,Object> one = new LinkedHashMap<>();
            one.put("recipient", entry.recipient());
            if (!entry.variables().isEmpty()) one.put("variables", entry.variables());
            entries.add(one);
        }
        map.put("recipients", entries);
        return finish(map, c);
    }
    static byte[] sender(SenderCreateInput input) {
        MsgmcpException.require(input != null && e164(input.canonicalSender()));
        return boundedJSON(Map.of("canonical_sender", input.canonicalSender()));
    }
    static Map<String,String> senderPage(SenderQuery query) {
        return pageValues(query == null ? null : query.limit(), query == null ? null : query.cursor(), "cursor");
    }
    static byte[] suppression(SuppressionCreateInput input) {
        MsgmcpException.require(input != null);
        visible(input.senderId(), 128);
        MsgmcpException.require(e164(input.recipient()));
        Map<String,Object> map = new LinkedHashMap<>();
        map.put("sender_id", input.senderId()); map.put("recipient", input.recipient());
        return boundedJSON(map);
    }
    static byte[] suppressionRelease(SuppressionReleaseInput input) {
        MsgmcpException.require(input != null && input.expectedVersion() > 0);
        return boundedJSON(Map.of("expected_version", input.expectedVersion()));
    }
    static boolean e164(String value) { return value != null && value.matches("\\+[1-9][0-9]{7,14}"); }
    private static byte[] boundedJSON(Map<String,Object> value) {
        byte[] result = Json.write(value).getBytes(StandardCharsets.UTF_8);
        MsgmcpException.require(result.length <= 16384);
        return result;
    }
    static byte[] quote(QuoteInput input) {
        MsgmcpException.require(input != null && quoteProduct(input.productCode())
            && input.quantity() >= 1 && input.quantity() <= 1000000);
        Map<String,Object> map = new LinkedHashMap<>();
        map.put("product_code", input.productCode());
        map.put("quantity", input.quantity());
        return Json.write(map).getBytes(StandardCharsets.UTF_8);
    }
    static Map<String,String> walletEntries(WalletEntriesQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query == null) return values;
        if (query.limit() != null) {
            MsgmcpException.require(query.limit() >= 1 && query.limit() <= 100);
            values.put("limit", query.limit().toString());
        }
        if (query.cursor() != null) {
            MsgmcpException.require(Results.walletCursor(query.cursor()));
            values.put("cursor", query.cursor());
        }
        return values;
    }
    static void walletSort(String sort, String order) {
        MsgmcpException.require((sort == null || sort.equals("created_at"))
            && (order == null || order.equals("asc") || order.equals("desc")));
    }
    static Map<String,String> page(PageQuery query, String cursorName) {
        return pageValues(query == null ? null : query.limit(), query == null ? null : query.cursor(), cursorName);
    }
    private static Map<String,String> pageValues(Integer limit, String cursor, String cursorName) {
        Map<String,String> values = new LinkedHashMap<>();
        if (limit != null) {
            MsgmcpException.require(limit >= 1 && limit <= 100);
            values.put("limit", limit.toString());
        }
        if (cursor != null) { visible(cursor, cursorName.equals("cursor") ? 256 : 128); values.put(cursorName, cursor); }
        return values;
    }
    static Map<String,String> filter(MessageFilter filter) {
        MsgmcpException.require(filter != null && filter.from() != null && filter.to() != null
            && filter.from().isBefore(filter.to()) && Duration.between(filter.from(), filter.to()).compareTo(Duration.ofDays(31)) <= 0);
        Map<String,String> values = new LinkedHashMap<>();
        values.put("from", time(filter.from())); values.put("to", time(filter.to()));
        if (filter.status() != null) { MsgmcpException.require(STATES.contains(filter.status())); values.put("status", filter.status()); }
        if (filter.type() != null) {
            MsgmcpException.require(MessageChannels.ALL.contains(filter.type().name()));
            values.put("type", filter.type().name());
        }
        return values;
    }
    // The closed monthly window is bounded here so an unbounded metrics read never reaches the server.
    static Map<String,String> metrics(MetricsWindow window) {
        MsgmcpException.require(window != null && window.until() != null);
        int months = window.months() == null ? 1 : window.months();
        MsgmcpException.require(months >= 1 && months <= 12);
        Map<String,String> values = new LinkedHashMap<>();
        values.put("until", time(window.until())); values.put("months", Integer.toString(months));
        if (window.type() != null) {
            MsgmcpException.require(MessageChannels.ALL.contains(window.type().name()));
            values.put("type", window.type().name());
        }
        return values;
    }
    // One aggregate read is exactly the search filter plus the required axis.
    static Map<String,String> aggregate(AggregateDimension dimension, MessageFilter bounds) {
        MsgmcpException.require(dimension != null);
        Map<String,String> values = new LinkedHashMap<>();
        values.put("dimension", dimension.name().toLowerCase(java.util.Locale.ROOT));
        values.putAll(filter(bounds));
        return values;
    }
    static String time(java.time.Instant value) {
        String text = value.toString();
        MsgmcpException.require(value.getNano() % 1000 == 0 && text.matches("[0-9]{4}-.+Z")
            && !text.startsWith("0000-") && !text.equals("0001-01-01T00:00:00Z"));
        if (text.contains(".")) text = text.replaceFirst("0+Z$", "Z");
        return text;
    }
    static String query(Map<String,String> values) {
        return values.isEmpty() ? "" : "?" + String.join("&", values.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue())).toList());
    }
}
