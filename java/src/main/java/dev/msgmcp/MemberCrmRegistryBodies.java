package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberCrmModels.*;

/**
 * Request bodies of head 108's registry writes (CRM22, CRM23, CRM25, CRM36), refused before
 * anything is sent when they leave the contract. A console label follows the server's rule:
 * printable text without a leading or trailing space, counted in code points; on a patch an
 * empty string clears it, on a create it is refused.
 */
final class MemberCrmRegistryBodies {
    private MemberCrmRegistryBodies() {}
    private static final List<String> RESERVED = List.of("phone", "email", "name", "external_id");
    private static final String EVENT_NAME = "[a-z][a-z0-9_.:]{0,63}";

    static boolean label(String value, int maximum, boolean allowEmpty) {
        if (value == null || !value.equals(value.strip())) return false;
        int length = value.codePointCount(0, value.length());
        if (length > maximum || length == 0 && !allowEmpty) return false;
        return value.codePoints().noneMatch(code -> code < 0x20 || code == 0x7f);
    }
    private static void labels(Map<String,Object> body, String displayName, String description, boolean patch) {
        if (displayName != null) {
            MsgmcpException.require(label(displayName, 64, patch));
            body.put("display_name", displayName);
        }
        if (description != null) {
            MsgmcpException.require(label(description, 500, patch));
            body.put("description", description);
        }
    }
    private static Map<String,Object> schema(Map<String,CrmPropertyType> schema) {
        MsgmcpException.require(schema.size() <= 20);
        Map<String,Object> out = new LinkedHashMap<>();
        schema.forEach((property, type) -> {
            MsgmcpException.require(property != null && property.matches(MemberCrmResults.PROPERTY) && type != null);
            out.put(property, type.name());
        });
        return out;
    }

    static Map<String,Object> attributeCreate(CrmAttributeInput input) {
        MsgmcpException.require(input != null && input.key() != null && input.key().matches(MemberCrmResults.ATTRIBUTE_KEY)
            && !RESERVED.contains(input.key()) && input.type() != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("key", input.key());
        body.put("type", input.type().name());
        if (input.piiClass() != null) body.put("pii_class", input.piiClass().name());
        labels(body, input.displayName(), input.description(), false);
        return body;
    }
    static Map<String,Object> attributePatch(CrmAttributePatch patch) {
        MsgmcpException.require(patch != null && MemberCrmResults.version(patch.expectedVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.state() != null) body.put("state", patch.state().name());
        if (patch.piiClass() != null) body.put("pii_class", patch.piiClass().name());
        labels(body, patch.displayName(), patch.description(), true);
        MsgmcpException.require(body.size() >= 2);
        return body;
    }
    /** The ingest name rule, plus no run of six digits (a phone number or an id). */
    static Map<String,Object> eventNameCreate(CrmEventNameInput input) {
        MsgmcpException.require(input != null && input.name() != null && input.name().matches(EVENT_NAME)
            && !input.name().matches(".*[0-9]{6}.*"));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("name", input.name());
        labels(body, input.displayName(), input.description(), false);
        if (input.propertySchema() != null) body.put("property_schema", schema(input.propertySchema()));
        return body;
    }
    static Map<String,Object> eventNamePatch(CrmEventNamePatch patch) {
        MsgmcpException.require(patch != null && MemberCrmResults.version(patch.expectedVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.state() != null) body.put("state", patch.state().name());
        labels(body, patch.displayName(), patch.description(), true);
        if (patch.propertySchema() != null) body.put("property_schema", schema(patch.propertySchema()));
        MsgmcpException.require(body.size() >= 2);
        return body;
    }
}
