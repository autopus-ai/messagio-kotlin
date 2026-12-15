package dev.msgmcp;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberMessagingModels.*;

/**
 * Member message-group routes (MGR01-MGR07) and the member saved-text routes (R06-R10). A filter
 * the caller did not supply is never sent, and a mutation carries the caller's own idempotency
 * key on exactly the routes that declare the header.
 */
public final class MemberMessagingApi {
    private static final List<String> SEND_TYPES = List.of("SMS", "LMS", "AUTO");
    private static final List<String> SAVED_TYPES = List.of("SMS", "LMS", "MMS", "AUTO");
    private static final List<String> CLASSIFICATIONS = List.of("TRANSACTIONAL", "ADVERTISEMENT");
    private static final List<String> GROUP_STATES =
        List.of("WAITING", "DISPATCHING", "COMPLETED", "CANCELLED", "FAILED", "PARTIAL");
    private final MemberRoutes routes;
    MemberMessagingApi(MemberRoutes routes) { this.routes = routes; }

    private String groups(String suffix) { return routes.v1("/message-groups" + suffix); }
    private String savedTexts(String suffix) { return routes.v1("/saved-texts" + suffix); }
    private static void limit(Map<String,String> values, Integer value) {
        if (value == null) return;
        MsgmcpException.require(value >= 1 && value <= 100);
        values.put("limit", value.toString());
    }
    private static void cursor(Map<String,String> values, String name, String value) {
        if (value == null) return;
        Inputs.visible(value, 512);
        values.put(name, value);
    }

    /**
     * The Alimtalk message history. The window is required and canonical UTC; the route declares
     * a 31-day maximum and a from-inclusive, to-exclusive window, so an inverted or over-long
     * window is refused here instead of being clamped into something the caller did not ask for.
     */
    public AlimtalkMessagePage listAlimtalkMessages(AlimtalkQuery query) {
        MsgmcpException.require(query != null && query.from() != null && query.to() != null
            && query.from().isBefore(query.to())
            && Duration.between(query.from(), query.to()).compareTo(Duration.ofDays(31)) <= 0);
        Map<String,String> values = new LinkedHashMap<>();
        values.put("from", Inputs.time(query.from()));
        values.put("to", Inputs.time(query.to()));
        if (query.status() != null) {
            MsgmcpException.require(Inputs.STATES.contains(query.status()));
            values.put("status", query.status());
        }
        limit(values, query.limit());
        if (query.afterId() != null) {
            Inputs.visible(query.afterId(), 128);
            values.put("after_id", query.afterId());
        }
        String url = routes.v1("/kakao/alimtalk/messages") + Inputs.query(values);
        return MemberMessagingResults.alimtalk(routes.read(url), query);
    }

    /** MGR01: accepts an immediate group. A repeated key is answered 200 and projected as a replay. */
    public MessageGroupAcceptance createMessageGroup(MessageGroupCreateInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("sender_id", sender(input.senderId()));
        body.put("requested_type", type(input.requestedType(), SEND_TYPES));
        body.put("mode", "NORMAL");
        body.put("classification", classification(input.classification()));
        if (input.title() != null) { Inputs.bytes(input.title(), 65536, false); body.put("title", input.title()); }
        Inputs.bytes(input.body(), 65536, true);
        body.put("body", input.body());
        // Exactly one audience is named and only that one is sent; neither is chosen for the caller.
        MsgmcpException.require((input.recipients() == null) != (input.audienceSnapshotId() == null));
        if (input.recipients() != null) body.put("recipients", recipients(input.recipients()));
        else body.put("audience_snapshot_id", audienceSnapshot(input.audienceSnapshotId()));
        return MemberMessagingResults.acceptance(
            routes.accept(groups(""), "POST", Json.write(body), idempotencyKey, 1048576, 202, 200), 202);
    }

    /** MGR02: lists group headers. Only a supplied filter reaches the server. */
    public MessageGroupPage listMessageGroups(MessageGroupQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) {
            limit(values, query.limit());
            cursor(values, "cursor", query.cursor());
            if (query.state() != null) {
                MsgmcpException.require(GROUP_STATES.contains(query.state()));
                values.put("state", query.state());
            }
            // The window is declared as a pair with a positive span of at most 31 days.
            MsgmcpException.require(query.from() == null == (query.until() == null));
            if (query.from() != null) {
                MsgmcpException.require(query.from().isBefore(query.until())
                    && Duration.between(query.from(), query.until()).compareTo(Duration.ofDays(31)) <= 0);
                values.put("from", Inputs.time(query.from()));
                values.put("until", Inputs.time(query.until()));
            }
        }
        return MemberMessagingResults.page(routes.read(groups("") + Inputs.query(values)));
    }

    /** MGR03: one group with its item page. */
    public MessageGroupDetail getMessageGroup(String reservationId, MessageGroupItemQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) {
            if (query.itemLimit() != null) {
                MsgmcpException.require(query.itemLimit() >= 1 && query.itemLimit() <= 100);
                values.put("item_limit", query.itemLimit().toString());
            }
            cursor(values, "item_cursor", query.itemCursor());
        }
        String url = groups("/" + Inputs.segment(reservationId)) + Inputs.query(values);
        MessageGroupDetail detail = MemberMessagingResults.detail(routes.read(url));
        Results.protocol(detail.header().reservationId().equals(reservationId));
        return detail;
    }

    /** MGR04: the editable composition of a group that is about to be resent. */
    public MessageGroupResendSource resendSource(String sourceGroupId) {
        String url = groups("/" + Inputs.segment(sourceGroupId) + "/resend-source");
        return MemberMessagingResults.resendSource(routes.read(url), sourceGroupId);
    }

    /** MGR05: resends a source group; the server copies the recipients. */
    public MessageGroupAcceptance resendMessageGroup(String sourceGroupId, MessageGroupResendInput input,
            String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null && input.sourceVersion() >= 1
            && input.sourceVersion() <= 9007199254740991L);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("source_version", input.sourceVersion());
        body.put("selection", selection(input.selection()));
        body.put("sender_id", sender(input.senderId()));
        body.put("requested_type", type(input.requestedType(), SEND_TYPES));
        body.put("mode", "NORMAL");
        body.put("classification", classification(input.classification()));
        if (input.title() != null) { Inputs.bytes(input.title(), 65536, false); body.put("title", input.title()); }
        Inputs.bytes(input.body(), 65536, true);
        body.put("body", input.body());
        String url = groups("/" + Inputs.segment(sourceGroupId) + "/resend");
        return MemberMessagingResults.acceptance(
            routes.accept(url, "POST", Json.write(body), idempotencyKey, 1048576, 202, 200), 202);
    }

    /** MGR06: only the failed recipients of one group. */
    public MessageGroupFailedPage listFailedRecipients(String reservationId, MessageGroupFailedQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) { limit(values, query.limit()); cursor(values, "cursor", query.cursor()); }
        String url = groups("/" + Inputs.segment(reservationId) + "/failed-recipients") + Inputs.query(values);
        return MemberMessagingResults.failed(routes.read(url), reservationId);
    }

    /** MGR07: places one message inside its owning group. This read carries no parameters. */
    public MessageGroupContext messageGroupContext(String messageId) {
        String url = groups("/messages/" + Inputs.segment(messageId) + "/group-context");
        return MemberMessagingResults.context(routes.read(url));
    }

    /** R06: stores a composition. A repeated key is answered 200 and flagged as a replay. */
    public SavedText createSavedText(SavedTextCreateInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("name", savedName(input.name()));
        body.put("requested_type", type(input.requestedType(), SAVED_TYPES));
        body.put("content", savedContent(input.content()));
        body.put("media", media(input.media()));
        return MemberMessagingResults.savedText(
            routes.accept(savedTexts(""), "POST", Json.write(body), idempotencyKey, 16384, 201, 200).body(), true);
    }

    /** R07: lists stored compositions. */
    public SavedTextPage listSavedTexts(SavedTextQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null) { limit(values, query.limit()); cursor(values, "cursor", query.cursor()); }
        return MemberMessagingResults.savedTexts(routes.read(savedTexts("") + Inputs.query(values)));
    }

    /** R08: one stored composition. */
    public SavedText getSavedText(String savedTextId) {
        SavedText text = MemberMessagingResults.savedText(
            routes.read(savedTexts("/" + Inputs.segment(savedTextId))), false);
        Results.protocol(text.savedTextId().equals(savedTextId));
        return text;
    }

    /** R09: a compare-and-set update; only the supplied fields are sent. */
    public SavedText updateSavedText(String savedTextId, SavedTextUpdateInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input != null && input.expectedVersion() >= 1
            && input.expectedVersion() <= 9007199254740991L);
        Map<String,Object> body = new LinkedHashMap<>();
        if (input.name() != null) body.put("name", savedName(input.name()));
        if (input.requestedType() != null) body.put("requested_type", type(input.requestedType(), SAVED_TYPES));
        if (input.content() != null) body.put("content", savedContent(input.content()));
        if (input.media() != null) body.put("media", media(input.media()));
        MsgmcpException.require(!body.isEmpty());
        body.put("expected_version", input.expectedVersion());
        String url = savedTexts("/" + Inputs.segment(savedTextId));
        SavedText text = MemberMessagingResults.savedText(
            routes.accept(url, "PATCH", Json.write(body), idempotencyKey, 16384, 200).body(), true);
        Results.protocol(text.savedTextId().equals(savedTextId));
        return text;
    }

    /**
     * R10: deletes a stored composition. The expected version travels in the query string and the
     * route declares 204, so there is nothing to project.
     */
    public void deleteSavedText(String savedTextId, long expectedVersion, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(expectedVersion >= 1 && expectedVersion <= 9007199254740991L);
        String url = savedTexts("/" + Inputs.segment(savedTextId)) + "?expected_version=" + expectedVersion;
        routes.remove(url, "DELETE", null, idempotencyKey);
    }

    private static String sender(String value) { Inputs.visible(value, 128); return value; }
    private static String audienceSnapshot(String value) {
        MsgmcpException.require(value.matches("aud_[A-Za-z0-9_-]{1,124}"));
        return value;
    }
    private static String type(String value, List<String> allowed) {
        MsgmcpException.require(allowed.contains(value));
        return value;
    }
    private static String classification(String value) {
        MsgmcpException.require(CLASSIFICATIONS.contains(value));
        return value;
    }
    private static String savedName(String value) { Inputs.bytes(value, 64, true); return value; }
    private static String savedContent(String value) { Inputs.bytes(value, 2000, true); return value; }
    private static List<Object> media(List<String> assets) {
        MsgmcpException.require(assets != null && assets.size() <= 1);
        List<Object> out = new ArrayList<>();
        for (String asset : assets) { Inputs.visible(asset, 128); out.add(Map.of("asset_id", asset)); }
        return out;
    }
    private static List<Object> recipients(List<MessageGroupRecipient> list) {
        MsgmcpException.require(list != null && !list.isEmpty() && list.size() <= 1000);
        List<Object> out = new ArrayList<>();
        for (MessageGroupRecipient entry : list) {
            MsgmcpException.require(entry != null && Inputs.e164(entry.recipient()));
            Map<String,Object> item = new LinkedHashMap<>();
            item.put("recipient", entry.recipient());
            if (entry.variables() != null) {
                MsgmcpException.require(entry.variables().size() <= 16);
                Map<String,Object> variables = new LinkedHashMap<>();
                entry.variables().forEach((name, value) -> {
                    MsgmcpException.require(name != null && !name.isEmpty() && name.length() <= 32);
                    Inputs.bytes(value, 512, false);
                    variables.put(name, value);
                });
                item.put("variables", variables);
            }
            out.add(item);
        }
        return out;
    }
    private static Map<String,Object> selection(MessageGroupResendSelection value) {
        MsgmcpException.require(value != null);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("kind", value.kind());
        if ("ORDINALS".equals(value.kind())) {
            List<Long> ordinals = value.ordinals();
            MsgmcpException.require(ordinals != null && !ordinals.isEmpty() && ordinals.size() <= 1000
                && ordinals.size() == java.util.Set.copyOf(ordinals).size());
            for (Long ordinal : ordinals) MsgmcpException.require(ordinal != null && ordinal >= 1 && ordinal <= 1000);
            out.put("ordinals", List.copyOf(ordinals));
        } else {
            MsgmcpException.require(("ALL".equals(value.kind()) || "FAILED".equals(value.kind()))
                && value.ordinals() == null);
        }
        return out;
    }
}
