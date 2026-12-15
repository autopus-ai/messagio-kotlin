package dev.msgmcp;

import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.Models.*;

final class Results {
    private static final List<String> REGISTRATION_STATES = List.of("pending", "approved", "rejected");
    private static final List<String> CHANNELS = MessageChannels.ALL;
    private static final List<String> REVIEW_STATES = List.of("pending", "in_review", "approved", "rejected");
    private static final List<String> EFFECTIVE_STATES = List.of("pending", "in_review", "approved", "rejected", "blocked");
    private static final List<String> HISTORY_OPERATIONS = List.of("created", "assigned", "approved", "rejected", "blocked", "unblocked");
    private static final List<String> HISTORY_REASONS = List.of("identity_unverified", "ownership_unverified", "policy_risk",
        "risk_hold", "security_hold", "operator_hold", "issue_resolved", "false_positive");
    static void protocol(boolean ok) { if (!ok) throw MsgmcpException.protocol(); }
    static MessageType type(Map<String,Object> map) {
        String s = Json.string(map, "resolved_type");
        protocol(CHANNELS.contains(s)); return MessageType.valueOf(s);
    }
    static MessageStatus status(Map<String,Object> m) { return status(m, Inputs.STATES); }
    static MessageStatus status(Map<String,Object> m, List<String> states) {
        String state = Json.string(m,"state"), mode = Json.string(m,"mode"), id = Json.string(m,"message_id");
        protocol(states.contains(state) && List.of("NORMAL", "TEST").contains(mode));
        protocol(id.matches("[!-~]{1,128}") && Json.string(m,"recipient_mask").matches("\\*{8}[0-9]{4}"));
        return new MessageStatus(id, state, type(m), Mode.valueOf(mode), Json.number(m,"title_bytes"),
            Json.number(m,"body_bytes"), Json.number(m,"media_count"), Json.string(m,"recipient_mask"));
    }
    static Message message(Map<String,Object> m) { return SendResults.message(m); }
    static MessageGroup group(Map<String,Object> m) { return SendResults.group(m); }
    static Preview preview(Map<String,Object> m) { return PreviewResults.preview(m); }
    static MediaAsset media(Map<String,Object> m) {
        String id = Json.string(m,"asset_id"); long size = Json.number(m,"byte_count");
        protocol(id.matches("[!-~]{1,128}") && size > 0 && size <= 200000 && Json.string(m,"mime_type").equals("image/jpeg"));
        return new MediaAsset(id, "image/jpeg", size);
    }
    static Money money(Object value) {
        Map<String,Object> m = Json.object(value);
        protocol(Json.string(m,"currency").equals("KRW") && Json.number(m,"scale") == 2);
        return new Money("KRW", 2, Json.number(m,"amount_minor"));
    }
    static WalletBalance wallet(Map<String,Object> m) {
        Money posted = money(m.get("posted")), held = money(m.get("held")), available = money(m.get("available"));
        protocol(posted.amountMinor() - held.amountMinor() == available.amountMinor());
        return new WalletBalance(posted, held, available);
    }
    static Money positiveMoney(Object value) {
        Money result = money(value);
        protocol(result.amountMinor() > 0);
        return result;
    }
    static Money signedMoney(Object value) {
        Map<String,Object> m = Json.object(value);
        protocol(Json.string(m,"currency").equals("KRW") && Json.number(m,"scale") == 2);
        return new Money("KRW", 2, Json.signedNumber(m,"amount_minor"));
    }
    // The status (201 created, 200 replayed) is the runtime core's; the replay flag states it.
    static Quote quote(Map<String,Object> m, QuoteInput input) {
        String id = Json.string(m,"quote_id"), product = Json.string(m,"product_code");
        long quantity = Json.number(m,"quantity");
        Money unit = positiveMoney(m.get("unit")), total = positiveMoney(m.get("total"));
        Object replayValue = m.get("replayed");
        protocol(id.matches("[!-~]{1,128}") && Inputs.quoteProduct(product)
            && product.equals(input.productCode()) && quantity == input.quantity()
            && quantity >= 1 && quantity <= 1000000 && replayValue instanceof Boolean);
        long expected;
        try { expected = Math.multiplyExact(unit.amountMinor(), quantity); }
        catch (ArithmeticException error) { throw MsgmcpException.protocol(); }
        boolean replayed = (Boolean)replayValue;
        protocol(expected == total.amountMinor());
        return new Quote(id, product, quantity, unit, total, timestamp(Json.string(m,"expires_at")), replayed);
    }
    static WalletEntry walletEntry(Object value) {
        Map<String,Object> m = Json.object(value);
        String id = Json.string(m,"entry_id");
        protocol(!id.isEmpty());
        return new WalletEntry(id, signedMoney(m.get("delta")), timestamp(Json.string(m,"created_at")));
    }
    /** The ledger cursor is the signed envelope "&lt;payload&gt;.&lt;signature&gt;", both base64url, at most 512 characters. */
    static boolean walletCursor(String cursor) {
        return cursor.length() <= 512 && cursor.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    }
    static WalletEntriesPage walletEntries(Map<String,Object> m, WalletEntriesQuery query) {
        protocol(m.get("entries") instanceof List<?>
            && m.keySet().stream().allMatch(k -> k.equals("entries") || k.equals("next_cursor")));
        List<?> values = (List<?>)m.get("entries");
        int limit = query == null || query.limit() == null ? 50 : query.limit();
        protocol(values.size() <= limit);
        String cursor = null;
        if (m.containsKey("next_cursor")) {
            cursor = Json.string(m,"next_cursor");
            protocol(walletCursor(cursor));
        }
        return new WalletEntriesPage(values.stream().map(Results::walletEntry).toList(), cursor);
    }
    static Sender sender(Map<String,Object> m) {
        String id = Json.string(m,"sender_id"), mask = Json.string(m,"sender_mask");
        String registration = Json.string(m,"registration_status"), review = Json.string(m,"review_state");
        String effective = Json.string(m,"effective_state");
        long registrationVersion = Json.number(m,"registration_version"), policyVersion = Json.number(m,"policy_version");
        protocol(!id.isEmpty() && mask.matches("\\*{8}[0-9]{4}")
            && REGISTRATION_STATES.contains(registration) && registrationVersion > 0
            && REVIEW_STATES.contains(review) && policyVersion > 0 && EFFECTIVE_STATES.contains(effective));
        return new Sender(id, mask, registration, registrationVersion, review, policyVersion, effective);
    }
    static Sender createdSender(Map<String,Object> m, SenderCreateInput input) {
        Sender result = sender(m);
        String canonical = input.canonicalSender();
        protocol(result.senderMask().regionMatches(8, canonical, canonical.length() - 4, 4));
        return result;
    }
    static Sender sender(Map<String,Object> m, String expectedID) {
        Sender result = sender(m);
        protocol(result.senderId().equals(expectedID));
        return result;
    }
    static SenderHistoryEntry senderHistoryEntry(Object value) {
        Map<String,Object> m = Json.object(value);
        long version = Json.number(m,"policy_version");
        String operation = Json.string(m,"operation"), registration = Json.string(m,"registration_status");
        String review = Json.string(m,"review_state"), effective = Json.string(m,"effective_state");
        String reason = m.containsKey("reason") ? Json.string(m,"reason") : null;
        protocol(version > 0 && HISTORY_OPERATIONS.contains(operation)
            && (reason == null || HISTORY_REASONS.contains(reason)) && REGISTRATION_STATES.contains(registration)
            && REVIEW_STATES.contains(review) && EFFECTIVE_STATES.contains(effective));
        return new SenderHistoryEntry(version, operation, reason, registration, review, effective);
    }
    static SenderHistoryPage senderHistory(Map<String,Object> m, SenderQuery query) {
        protocol(m.get("events") instanceof List<?>
            && m.keySet().stream().allMatch(k -> k.equals("events") || k.equals("next_cursor")));
        List<?> values = (List<?>)m.get("events");
        int limit = query == null || query.limit() == null ? 50 : query.limit();
        protocol(values.size() <= limit);
        String cursor = null;
        if (m.containsKey("next_cursor")) {
            cursor = Json.string(m,"next_cursor");
            protocol(cursor.matches("[!-~]{1,256}"));
        }
        return new SenderHistoryPage(values.stream().map(Results::senderHistoryEntry).toList(), cursor);
    }
    static Suppression suppression(Map<String,Object> m) {
        String id = Json.string(m,"suppression_id"), sender = Json.string(m,"sender_id");
        String mask = Json.string(m,"recipient_mask"), source = Json.string(m,"source"), state = Json.string(m,"state");
        long version = Json.number(m,"version");
        protocol(!id.isEmpty() && !sender.isEmpty()
            && mask.matches("\\+\\*{2,11}[0-9]{4}") && (source.equals("customer") || source.equals("provider_opt_out"))
            && (state.equals("ACTIVE") || state.equals("RELEASED")) && version > 0);
        return new Suppression(id, sender, mask, source, state, version);
    }
    // A replayed create (200) may answer a later version; a fresh one is the customer's first.
    static Suppression createdSuppression(Map<String,Object> m, SuppressionCreateInput input) {
        Suppression result = suppression(m);
        String recipient = input.recipient(), mask = result.recipientMask();
        protocol(result.senderId().equals(input.senderId()) && mask.length() == recipient.length()
            && mask.regionMatches(mask.length() - 4, recipient, recipient.length() - 4, 4)
            && result.state().equals("ACTIVE") && result.version() >= 1);
        return result;
    }
    static Suppression releasedSuppression(Map<String,Object> m, String expectedID, SuppressionReleaseInput input) {
        Suppression result = suppression(m);
        long next;
        try { next = Math.addExact(input.expectedVersion(), 1); }
        catch (ArithmeticException error) { throw MsgmcpException.protocol(); }
        protocol(result.suppressionId().equals(expectedID) && result.source().equals("customer")
            && result.state().equals("RELEASED") && result.version() == next);
        return result;
    }
    static Page page(Map<String,Object> m, String rows, String cursor) {
        return page(m, rows, cursor, false);
    }
    // recent selects the newest-first order: its cursor is the compound creation-instant and
    // identifier keyset of the page's last row, where the default order uses the identifier.
    // A cursor that does not name the last row is refused in either order.
    static Page page(Map<String,Object> m, String rows, String cursor, boolean recent) {
        protocol(m.get(rows) instanceof List<?> && m.keySet().stream().allMatch(k -> k.equals(rows) || k.equals(cursor)));
        List<?> values = (List<?>)m.get(rows); protocol(values.size() <= 100);
        List<Map<String,Object>> items = values.stream().map(Json::object).toList();
        Object next = m.get(cursor); protocol(next == null || next instanceof String s && s.matches("[!-~]{1," + (cursor.equals("next_after_id") ? 128 : 256) + "}"));
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Map<String,Object> item : items) {
            if (rows.equals("messages")) {
                Map<String,Object> copy = new java.util.LinkedHashMap<>(item); copy.remove("created_at"); copy.put("replayed", false); message(copy);
                protocol(Json.number(item,"title_bytes") <= 64 && Json.number(item,"body_bytes") >= 1
                    && Json.number(item,"body_bytes") <= 2000 && Json.number(item,"media_count") <= 1);
                timestamp(Json.string(item,"created_at"));
            } else if (rows.equals("senders")) {
                sender(item);
            } else {
                Suppression suppression = suppression(item);
                protocol(ids.add(suppression.suppressionId()));
            }
        }
        if (rows.equals("messages") && next != null) {
            protocol(!items.isEmpty());
            Map<String,Object> last = items.get(items.size() - 1);
            String expected = Json.string(last, "message_id");
            if (recent) {
                java.time.Instant at = timestamp(Json.string(last, "created_at"));
                expected = Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1000000L),
                    at.getNano() / 1000) + ":" + expected;
            }
            protocol(next.equals(expected));
        }
        return new Page(items, (String)next);
    }
    // Every channel the contract declares is reported. An absent channel is zero, not an
    // error; a key outside the declared set is refused rather than ignored. A breakdown must
    // account for the whole aggregate it slices, and each channel's states must add up to
    // that channel's own total.
    // The declared state counts of one slice, summed; states a newer server adds are tolerated.
    static long counts(Object value) {
        Map<String,Object> counts = Json.object(value);
        long sum = 0;
        for (String state : Inputs.STATES) sum = Math.addExact(sum,Json.number(counts,state));
        return sum;
    }
    // Every channel slice adds up to its total, and the slices to the whole.
    static void channels(Object value, long total) {
        try {
            long sum = 0;
            for (Object raw : Json.object(value).values()) {
                Map<String,Object> slice = Json.object(raw);
                long inner = counts(slice.get("state_counts"));
                protocol(inner == Json.number(slice,"total"));
                sum = Math.addExact(sum,inner);
            }
            protocol(sum == total);
        } catch (ArithmeticException e) { throw MsgmcpException.protocol(); }
    }
    // The window's state counts add up to its total, and its channel slices to the same total.
    static Map<String,Object> summary(Map<String,Object> m) {
        try {
            long total = counts(m.get("state_counts"));
            protocol(total == Json.number(m,"total"));
            channels(m.get("channels"),total);
        } catch (ArithmeticException e) { throw MsgmcpException.protocol(); }
        return m;
    }
    // Refuses a payload whose months are out of order or whose totals disagree with the counts
    // it carries.
    static Map<String,Object> metrics(Map<String,Object> m, int months) {
        timestamp(Json.string(m,"from")); timestamp(Json.string(m,"to"));
        protocol(m.get("months") instanceof List<?>);
        List<?> rows = (List<?>)m.get("months"); protocol(rows.size() == months);
        long total = 0; String previous = "";
        for (Object value : rows) {
            Map<String,Object> month = Json.object(value);
            String label = Json.string(month,"month");
            protocol(!label.isEmpty() && label.compareTo(previous) > 0); previous = label;
            try {
                long sum = counts(month.get("state_counts"));
                protocol(sum == Json.number(month,"total")); total = Math.addExact(total,sum);
                channels(month.get("channels"),sum);
            } catch (ArithmeticException e) { throw MsgmcpException.protocol(); }
        }
        protocol(total == Json.number(m,"total")); return m;
    }
    static java.time.Instant timestamp(String s) {
        try {
            java.time.Instant at = instant(s); protocol(s.equals(Inputs.time(at))); return at;
        } catch (RuntimeException e) { throw MsgmcpException.protocol(); }
    }
    static java.time.Instant instant(String s) {
        try { return java.time.Instant.parse(s); } catch (RuntimeException e) { throw MsgmcpException.protocol(); }
    }
    static Map<String,Object> pricing(Map<String,Object> m) {
        java.time.Instant now = instant(Json.string(m,"as_of"));
        protocol(m.get("rates") instanceof List<?>);
        List<?> rates = (List<?>)m.get("rates"); protocol(rates.size() >= 2 && rates.size() <= 3);
        java.util.Set<String> products = new java.util.HashSet<>();
        for (Object value : rates) {
            Map<String,Object> r = Json.object(value);
            String code = Json.string(r,"product_code");
            protocol(List.of("message.sms","message.lms","message.mms").contains(code) && products.add(code)
                && List.of("GLOBAL","WORKSPACE").contains(Json.string(r,"scope"))
                && !Json.string(r,"rate_id").isEmpty() && !Json.string(r,"version_id").isEmpty()
                && money(r.get("unit")).amountMinor() > 0 && !now.isBefore(instant(Json.string(r,"effective_from"))));
            if (r.get("effective_until") != null) protocol(now.isBefore(instant(Json.string(r,"effective_until"))));
        }
        protocol(products.containsAll(List.of("message.sms","message.lms"))); return m;
    }
}
