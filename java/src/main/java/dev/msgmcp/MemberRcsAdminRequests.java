package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberRcsAdminModels.*;

/**
 * Request builders for head 73. Each states exactly the members the route declares: an omitted
 * optional member stays omitted, so no business value is invented on the way out. The menu depth
 * and node ceilings, the page-size bounds and the message-length bounds are operator or server
 * configuration and are not mirrored here.
 */
final class MemberRcsAdminRequests {
    private MemberRcsAdminRequests() {}

    static Map<String,Object> chatbot(ChatbotForm form) {
        MsgmcpException.require(form != null && form.service() != null
            && form.replyMode() != null);
        MsgmcpException.require(form.name() != null && !form.name().isEmpty());
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("service", form.service().name());
        out.put("name", form.name());
        out.put("reply_mode", form.replyMode().name());
        text(out, "description", form.description());
        text(out, "agency_id", form.agencyId());
        text(out, "webhook_url", form.webhookUrl());
        text(out, "profile_media_url", form.profileMediaUrl());
        text(out, "background_media_url", form.backgroundMediaUrl());
        if (form.displayEnabled() != null) out.put("display_enabled", form.displayEnabled());
        if (form.inputEnabled() != null) out.put("input_enabled", form.inputEnabled());
        if (form.safetyChecked() != null) out.put("safety_checked", form.safetyChecked());
        if (form.menu() != null) {
            MsgmcpException.require(!form.menu().isEmpty());
            List<Object> nodes = new ArrayList<>();
            for (MenuNode node : form.menu()) nodes.add(menu(node));
            out.put("menu", nodes);
        }
        return out;
    }

    private static Map<String,Object> menu(MenuNode node) {
        MsgmcpException.require(node != null && node.type() != null
            && node.actionType() != null);
        MsgmcpException.require(node.postbackId() != null && !node.postbackId().isEmpty());
        MsgmcpException.require(node.title() != null && !node.title().isEmpty());
        MsgmcpException.require(node.order() >= 0 && node.order() <= 99);
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("postback_id", node.postbackId());
        text(out, "parent_id", node.parentId());
        out.put("type", node.type().name());
        out.put("title", node.title());
        out.put("order", (long) node.order());
        out.put("action_type", node.actionType().name());
        text(out, "action_value", node.actionValue());
        return out;
    }

    // Unlike the Kakao equivalent the advertiser name and both halves of the unsubscribe pair
    // are required here, and that asymmetry is the provider's rather than an oversight.
    static Map<String,Object> fallback(TemplateFallbackInput input) {
        MsgmcpException.require(input != null && input.messageType() != null);
        MsgmcpException.require(input.from() != null && input.from().matches("[0-9]{8,16}"));
        MsgmcpException.require(input.message() != null && !input.message().isEmpty());
        MsgmcpException.require(input.advertiserName() != null
            && !input.advertiserName().isEmpty());
        BlockCall call = input.blockCall();
        MsgmcpException.require(call != null && call.numberOf080() != null
            && call.numberOf080().matches("080[0-9]{4,13}"));
        MsgmcpException.require(call.pinNumber() != null
            && call.pinNumber().matches("[0-9]{4,12}"));
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("message_type", input.messageType().name());
        out.put("from", input.from());
        out.put("message", input.message());
        out.put("advertiser_name", input.advertiserName());
        Map<String,Object> block = new LinkedHashMap<>();
        block.put("number_of_080", call.numberOf080());
        block.put("pin_number", call.pinNumber());
        out.put("block_call", block);
        if (input.title() != null) {
            // A title is a long-message field: an SMS fallback cannot carry one.
            MsgmcpException.require(!input.title().isEmpty()
                && input.messageType() != FallbackMessageType.SMS);
            out.put("title", input.title());
        }
        if (input.images() != null) {
            MsgmcpException.require(input.messageType() == FallbackMessageType.MMS
                && !input.images().isEmpty() && input.images().size() <= 3);
            for (String image : input.images())
                MsgmcpException.require(image != null && !image.isEmpty());
            out.put("images", List.copyOf(input.images()));
        }
        // An omitted flag travels omitted. The server's decision is fail-closed, so omitting it
        // means advertising; substituting a value here would hide which the caller chose.
        if (input.isAd() != null) out.put("is_ad", input.isAd());
        return out;
    }

    static Map<String,Object> layout(LayoutInput input) {
        MsgmcpException.require(input != null);
        MsgmcpException.require(input.productCode() != null && !input.productCode().isEmpty());
        MsgmcpException.require(input.name() != null && !input.name().isEmpty());
        MsgmcpException.require(input.components() != null && !input.components().isEmpty()
            && input.components().size() <= 64);
        List<Object> components = new ArrayList<>();
        for (LayoutComponent component : input.components()) {
            MsgmcpException.require(component != null && component.slot() != null);
            MsgmcpException.require(component.componentId() != null
                && !component.componentId().isEmpty());
            Map<String,Object> one = new LinkedHashMap<>();
            one.put("component_id", component.componentId());
            text(one, "group_component_id", component.groupComponentId());
            one.put("slot", component.slot().name());
            one.put("button", component.button());
            components.add(one);
        }
        Map<String,Object> out = new LinkedHashMap<>();
        out.put("product_code", input.productCode());
        out.put("name", input.name());
        out.put("components", components);
        out.put("in_use", input.inUse());
        return out;
    }

    private static void text(Map<String,Object> out, String key, String value) {
        if (value == null) return;
        MsgmcpException.require(!value.isEmpty());
        out.put(key, value);
    }
}
