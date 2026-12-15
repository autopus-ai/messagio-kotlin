package dev.msgmcp;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.AdvertisingModels.*;
import static dev.msgmcp.Models.*;

/** The advertising request fields and the strict projections of the head-122 answer members. */
final class AdvertisingResults {
    // The contract's own codes (contracts/v1 message-composition $defs.compliance_warning), in the
    // order the server returns them.
    static final List<String> CODES = List.of("ad_prefix_missing", "ad_optout_missing", "ad_sender_missing",
        "ad_night_window", "ad_label_changed_type", "ad_night_deferred", "looks_like_advertisement");
    private static final List<String> SEVERITIES = List.of("ADVISORY", "ENFORCED");
    private static final List<String> LABEL_FIXES = List.of("exact", "leading_space_removed", "lookalike_replaced", "inserted");
    private static final List<String> COMPOSE = List.of("auto", "manual");
    private static final List<String> NIGHT = List.of("defer", "refuse", "allow");
    private static final Set<String> AD_KEYS = Set.of("applied", "compose", "sender_name", "opt_out_number",
        "title_label_fix", "label_fix", "sender_inserted", "footer_appended", "rendered_prefix", "rendered_suffix",
        "added_bytes", "type_before", "type_after");
    static final List<String> DEFERRAL_KEYS = List.of("status", "scheduled_at", "deferred_from");

    private AdvertisingResults() {}

    /** Writes the advertising request fields; any of them on a TRANSACTIONAL send is refused. */
    static void wire(Classification classification, AdOptions ad, Map<String,Object> map) {
        if (ad == null || ad.equals(AdOptions.NONE)) return;
        MsgmcpException.require(classification == Classification.ADVERTISEMENT);
        if (ad.compose() != null) { MsgmcpException.require(COMPOSE.contains(ad.compose())); map.put("ad_compose", ad.compose()); }
        if (ad.senderName() != null) {
            Inputs.bytes(ad.senderName(), 60, true);
            MsgmcpException.require(ad.senderName().codePointCount(0, ad.senderName().length()) <= 20);
            map.put("ad_sender_name", ad.senderName());
        }
        if (ad.nightPolicy() != null) { MsgmcpException.require(NIGHT.contains(ad.nightPolicy())); map.put("night_policy", ad.nightPolicy()); }
    }

    static long present(Map<String,Object> m, List<String> keys) { return keys.stream().filter(m::containsKey).count(); }

    // A present list is projected exactly or the whole answer is refused: each code is known,
    // appears once, and carries nothing beyond its code and severity.
    static List<ComplianceWarning> warnings(Map<String,Object> m) {
        if (!m.containsKey("compliance_warnings")) return List.of();
        Object value = m.get("compliance_warnings");
        Results.protocol(value instanceof List<?> list && !list.isEmpty() && list.size() <= CODES.size());
        List<ComplianceWarning> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object entry : (List<?>) value) {
            Map<String,Object> item = Json.object(entry);
            String code = Json.string(item, "code"), severity = Json.string(item, "severity");
            Results.protocol(item.size() == 2 && CODES.contains(code) && SEVERITIES.contains(severity) && seen.add(code));
            result.add(new ComplianceWarning(code, severity));
        }
        return List.copyOf(result);
    }

    private static String optional(Map<String,Object> m, String key) { return m.containsKey(key) ? Json.string(m, key) : null; }
    private static Long optionalNumber(Map<String,Object> m, String key) { return m.containsKey(key) ? Json.number(m, key) : null; }
    private static MessageType sendType(Map<String,Object> m, String key) {
        if (!m.containsKey(key) && !key.equals("resolved_type")) return null;
        String value = Json.string(m, key);
        Results.protocol(List.of("SMS", "LMS", "MMS").contains(value));
        return MessageType.valueOf(value);
    }
    private static boolean flag(Map<String,Object> m, String key) {
        Results.protocol(m.get(key) instanceof Boolean);
        return (Boolean) m.get(key);
    }

    static AdvertisingComposition advertising(Map<String,Object> m) {
        if (!m.containsKey("advertising")) return null;
        Map<String,Object> a = Json.object(m.get("advertising"));
        Results.protocol(AD_KEYS.containsAll(a.keySet()));
        AdvertisingComposition ad = new AdvertisingComposition(flag(a, "applied"), optional(a, "compose"),
            optional(a, "sender_name"), optional(a, "opt_out_number"), Json.string(a, "title_label_fix"),
            optional(a, "label_fix"), flag(a, "sender_inserted"), flag(a, "footer_appended"),
            Json.string(a, "rendered_prefix"), Json.string(a, "rendered_suffix"), Json.signedNumber(a, "added_bytes"),
            sendType(a, "type_before"), sendType(a, "type_after"));
        Results.protocol((ad.compose() == null || COMPOSE.contains(ad.compose()))
            && (ad.labelFix() == null || LABEL_FIXES.contains(ad.labelFix()))
            && (ad.titleLabelFix().isEmpty() || LABEL_FIXES.contains(ad.titleLabelFix()))
            && (ad.senderName() == null || !ad.senderName().isEmpty()
                && ad.senderName().codePointCount(0, ad.senderName().length()) <= 20)
            && (ad.optOutNumber() == null || ad.optOutNumber().matches("080[0-9]{5,10}")));
        return ad;
    }

    static MessagePrice price(Map<String,Object> m) {
        if (!m.containsKey("price")) return null;
        Map<String,Object> p = Json.object(m.get("price"));
        Results.protocol(Set.of("resolved_type", "unit_minor", "cost_minor", "before").containsAll(p.keySet()));
        PriceBefore before = null;
        if (p.containsKey("before")) {
            Map<String,Object> b = Json.object(p.get("before"));
            Results.protocol(Set.of("resolved_type", "unit_minor").containsAll(b.keySet()));
            before = new PriceBefore(sendType(b, "resolved_type"), optionalNumber(b, "unit_minor"));
        }
        return new MessagePrice(sendType(p, "resolved_type"), optionalNumber(p, "unit_minor"),
            optionalNumber(p, "cost_minor"), before);
    }

    /** The night deferral members, which come together or not at all. */
    static Deferral deferral(Map<String,Object> m) {
        long present = present(m, DEFERRAL_KEYS);
        if (present == 0) return null;
        String status = Json.string(m, "status");
        Results.protocol(present == 3 && status.equals("SCHEDULED"));
        try {
            return new Deferral(status, Instant.parse(Json.string(m, "scheduled_at")), Instant.parse(Json.string(m, "deferred_from")));
        } catch (DateTimeParseException e) {
            throw MsgmcpException.protocol();
        }
    }

    /** The optional ad_keywords list: 1-32 words of 1-32 characters. */
    static List<String> keywords(Map<String,Object> m) {
        if (!m.containsKey("ad_keywords")) return List.of();
        Results.protocol(m.get("ad_keywords") instanceof List<?> list && !list.isEmpty() && list.size() <= 32);
        List<String> words = new ArrayList<>();
        for (Object entry : (List<?>) m.get("ad_keywords")) {
            Results.protocol(entry instanceof String word && !word.isEmpty() && word.codePointCount(0, word.length()) <= 32);
            words.add((String) entry);
        }
        return List.copyOf(words);
    }
}
