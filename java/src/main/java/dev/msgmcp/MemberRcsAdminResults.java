package dev.msgmcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberRcsAdminModels.*;

/**
 * Projections for head 73. Each refuses rather than reinterprets: an answer this client cannot
 * describe completely is a protocol failure, not a partly understood value. A chatbot status
 * outside our eleven-value vocabulary is refused here, never coerced to UNKNOWN.
 */
final class MemberRcsAdminResults {
    private static final Set<String> CHATBOT_REQUIRED = Set.of("id", "brand_id", "state",
        "service");
    private static final Set<String> CHATBOT_FIELDS = Set.of("id", "brand_id", "state", "service",
        "name", "description", "approval_reason", "register_date", "update_date",
        "approval_date");
    private static final Set<String> FALLBACK_REQUIRED = Set.of("brand_id", "messagebase_id",
        "message_type", "from", "message", "advertiser_name", "block_call",
        "advertising_compliance");
    private static final Set<String> FALLBACK_FIELDS = Set.of("brand_id", "messagebase_id",
        "message_type", "from", "message", "advertiser_name", "block_call",
        "advertising_compliance", "title", "images", "is_ad");
    private static final Set<String> LAYOUT_REQUIRED = Set.of("product_code", "name",
        "components", "in_use");
    private static final Set<String> LAYOUT_FIELDS = Set.of("product_code", "name", "components",
        "in_use", "layout_id");
    private static final Set<String> ROW_REQUIRED = Set.of("stat_date", "brand_id",
        "messagebase_id", "card_number");
    private static final Set<String> ROW_FIELDS = Set.of("stat_date", "brand_id",
        "messagebase_id", "card_number", "chatbot_id", "group_id", "reaction_type",
        "delivered_count", "displayed_count", "click_count");
    private static final List<String> REACTIONS = List.of("button", "chipList", "image", "NA");

    private MemberRcsAdminResults() {}

    private static String optional(Map<String,Object> m, String key) {
        if (m.get(key) == null) return null;
        Results.protocol(m.get(key) instanceof String s && !s.isEmpty());
        return (String) m.get(key);
    }

    private static Long optionalCount(Map<String,Object> m, String key) {
        return m.get(key) == null ? null : Json.number(m, key);
    }

    private static List<Object> array(Object value) {
        // An empty collection is serialised as a null array; that is the same absence.
        if (value == null) return List.of();
        if (!(value instanceof List<?> rows)) throw MsgmcpException.protocol();
        return List.copyOf(rows);
    }

    static Chatbot chatbot(Object value, String brandId) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(CHATBOT_REQUIRED));
        Results.protocol(brandId.equals(Json.string(m, "brand_id")));
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id));
        ChatbotService service;
        try {
            service = ChatbotService.valueOf(Json.string(m, "service"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        return new Chatbot(id, brandId, ChatbotState.of(Json.string(m, "state")), service,
            optional(m, "name"), optional(m, "description"), optional(m, "approval_reason"),
            optional(m, "register_date"), optional(m, "update_date"),
            optional(m, "approval_date"));
    }

    static ChatbotPage chatbotPage(Map<String,Object> m, String brandId) {
        Results.protocol(m.keySet().containsAll(Set.of("chatbots", "offset", "limit", "total")));
        List<Chatbot> rows = new ArrayList<>();
        for (Object row : array(m.get("chatbots"))) rows.add(chatbot(row, brandId));
        long total = Json.number(m, "total");
        Results.protocol(total >= rows.size());
        return new ChatbotPage(List.copyOf(rows), Json.number(m, "offset"),
            Json.number(m, "limit"), total);
    }

    static List<Chatbot> chatbotList(Map<String,Object> m, String brandId) {
        Results.protocol(m.keySet().containsAll(Set.of("chatbots")));
        List<Chatbot> rows = new ArrayList<>();
        for (Object row : array(m.get("chatbots"))) rows.add(chatbot(row, brandId));
        return List.copyOf(rows);
    }

    static ChatbotAvailability availability(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(Set.of("availability")));
        try {
            return ChatbotAvailability.valueOf(Json.string(m, "availability"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
    }

    static String deletion(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(Set.of("deleted")));
        String deleted = Json.string(m, "deleted");
        Results.protocol(!deleted.isEmpty());
        return deleted;
    }

    static TemplateFallback fallback(Object value, String brandId) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(FALLBACK_REQUIRED));
        Results.protocol(brandId.equals(Json.string(m, "brand_id")));
        FallbackMessageType type;
        try {
            type = FallbackMessageType.valueOf(Json.string(m, "message_type"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        List<String> images = null;
        if (m.get("images") != null) {
            List<String> rows = new ArrayList<>();
            for (Object row : array(m.get("images"))) {
                Results.protocol(row instanceof String s && !s.isEmpty());
                rows.add((String) row);
            }
            // Images belong to the MMS fallback alone and the provider carries at most three.
            Results.protocol(rows.isEmpty()
                || (type == FallbackMessageType.MMS && rows.size() <= 3));
            images = List.copyOf(rows);
        }
        String title = optional(m, "title");
        // A title is a long-message field; an SMS fallback carrying one is not describable.
        Results.protocol(title == null || type != FallbackMessageType.SMS);
        Boolean isAd = null;
        if (m.get("is_ad") != null) {
            Results.protocol(m.get("is_ad") instanceof Boolean);
            isAd = (Boolean) m.get("is_ad");
        }
        Map<String,Object> call = Json.object(m.get("block_call"));
        Results.protocol(call.keySet().containsAll(Set.of("number_of_080", "pin_number")));
        String base = Json.string(m, "messagebase_id");
        Results.protocol(MemberResults.identifier(base));
        // Fail-closed: an absent flag means the send is advertising.
        return new TemplateFallback(brandId, base, type, Json.string(m, "from"), title,
            Json.string(m, "message"), images, Json.string(m, "advertiser_name"),
            new BlockCall(Json.string(call, "number_of_080"), Json.string(call, "pin_number")),
            isAd, !Boolean.FALSE.equals(isAd),
            MemberResults.advertisingCompliance(m.get("advertising_compliance")));
    }

    static FallbackPage fallbackPage(Map<String,Object> m, String brandId) {
        Results.protocol(m.keySet().containsAll(Set.of("fallbacks", "offset", "limit", "total")));
        List<TemplateFallback> rows = new ArrayList<>();
        for (Object row : array(m.get("fallbacks"))) rows.add(fallback(row, brandId));
        long total = Json.number(m, "total");
        Results.protocol(total >= rows.size());
        return new FallbackPage(List.copyOf(rows), Json.number(m, "offset"),
            Json.number(m, "limit"), total);
    }

    static Layout layout(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(LAYOUT_REQUIRED));
        Results.protocol(m.get("in_use") instanceof Boolean);
        List<LayoutComponent> components = new ArrayList<>();
        for (Object row : array(m.get("components"))) {
            Map<String,Object> one = Json.object(row);
            Results.protocol(one.keySet().containsAll(Set.of("component_id", "slot", "button")));
            Results.protocol(one.get("button") instanceof Boolean);
            LayoutSlot slot;
            try {
                slot = LayoutSlot.valueOf(Json.string(one, "slot"));
            } catch (IllegalArgumentException e) {
                throw MsgmcpException.protocol();
            }
            components.add(new LayoutComponent(Json.string(one, "component_id"),
                optional(one, "group_component_id"), slot, (Boolean) one.get("button")));
        }
        Results.protocol(!components.isEmpty() && components.size() <= 64);
        return new Layout(optional(m, "layout_id"), Json.string(m, "product_code"),
            Json.string(m, "name"), List.copyOf(components), (Boolean) m.get("in_use"));
    }

    static LayoutSurface layoutSurface(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(Set.of("layouts", "rules_fetched")));
        Results.protocol(m.get("rules_fetched") instanceof Boolean);
        List<Layout> rows = new ArrayList<>();
        for (Object row : array(m.get("layouts"))) rows.add(layout(row));
        // The inert-validation state is read from the answer, never inferred from a save.
        return new LayoutSurface(List.copyOf(rows), (Boolean) m.get("rules_fetched"));
    }

    static StatisticPage statistics(Map<String,Object> m, String brandId) {
        Results.protocol(m.keySet().containsAll(Set.of("kind", "rows")));
        StatisticKind kind;
        try {
            kind = StatisticKind.valueOf(Json.string(m, "kind"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        List<StatisticRow> rows = new ArrayList<>();
        for (Object value : array(m.get("rows"))) {
            Map<String,Object> row = Json.object(value);
            Results.protocol(row.keySet().containsAll(ROW_REQUIRED));
            Results.protocol(brandId.equals(Json.string(row, "brand_id")));
            String date = Json.string(row, "stat_date");
            Results.protocol(date.matches("[0-9]{8}"));
            String reaction = optional(row, "reaction_type");
            Results.protocol(reaction == null || REACTIONS.contains(reaction));
            // The NA template sentinel and the card-zero sentinel are carried unchanged:
            // rewriting either would turn "could not tell" into "there was none".
            rows.add(new StatisticRow(date, brandId, optional(row, "chatbot_id"),
                optional(row, "group_id"), Json.string(row, "messagebase_id"), reaction,
                Json.number(row, "card_number"), optionalCount(row, "delivered_count"),
                optionalCount(row, "displayed_count"), optionalCount(row, "click_count")));
        }
        return new StatisticPage(kind, List.copyOf(rows));
    }
}
