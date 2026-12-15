package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberCrmModels.*;
import static dev.msgmcp.MemberCrmResults.at;
import static dev.msgmcp.MemberCrmResults.bounded;
import static dev.msgmcp.MemberCrmResults.closed;
import static dev.msgmcp.MemberCrmResults.named;
import static dev.msgmcp.MemberCrmResults.version;

/**
 * Projections of head 108's registries, settings and usage (CRM21-CRM25, CRM30, CRM31,
 * CRM33, CRM36). Every count and limit is a long: the storage cap may reach 10^13 bytes, past
 * what an int holds, and the usage counts grow without a contract bound. Only the retention
 * months are ints.
 */
final class MemberCrmRegistryResults {
    private MemberCrmRegistryResults() {}
    private static final String EVENT_NAME = "[a-z][a-z0-9_.:]{0,63}";
    private static final long MAXIMUM = 9007199254740991L;

    /** A stored label: text of one to maximum code points, or null when none is set. */
    private static String label(Map<String,Object> m, String key, int maximum) {
        Object value = m.get(key);
        if (value == null) return null;
        Results.protocol(value instanceof String text && !text.isEmpty() && text.codePointCount(0, text.length()) <= maximum);
        return (String) value;
    }

    static CrmAttribute attribute(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "key", "type", "pii_class", "state", "display_name", "description", "created_source", "version", "created_at");
        String key = Json.string(m, "key");
        long version = Json.number(m, "version");
        Results.protocol(key.matches(MemberCrmResults.ATTRIBUTE_KEY) && version(version));
        return new CrmAttribute(key, named(CrmAttributeType.class, m.get("type")),
            named(CrmPiiClass.class, m.get("pii_class")), named(CrmAttributeState.class, m.get("state")),
            label(m, "display_name", 64), label(m, "description", 500),
            named(CrmAttributeSource.class, m.get("created_source")), version, at(m, "created_at"));
    }
    static CrmEventName eventName(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "id", "name", "state", "display_name", "description", "registered_source", "property_schema", "version",
            "first_seen_at", "last_seen_at");
        String name = Json.string(m, "name");
        long version = Json.number(m, "version");
        Results.protocol(name.matches(EVENT_NAME) && version(version));
        Map<String,Object> raw = Json.object(m.get("property_schema"));
        Results.protocol(raw.size() <= 20);
        Map<String,CrmPropertyType> schema = new LinkedHashMap<>();
        raw.forEach((property, type) -> {
            Results.protocol(property.matches(MemberCrmResults.PROPERTY));
            schema.put(property, named(CrmPropertyType.class, type));
        });
        return new CrmEventName((int) bounded(m, "id", 1, 500), name, named(CrmEventNameState.class, m.get("state")),
            label(m, "display_name", 64), label(m, "description", 500),
            named(CrmRegisteredSource.class, m.get("registered_source")), schema, version,
            at(m, "first_seen_at"), at(m, "last_seen_at"));
    }
    static CrmSettings settings(Map<String,Object> m) {
        closed(m, "schema_mode", "event_retention_months", "retention_months_max", "monthly_event_quota",
            "monthly_profile_quota", "version", "usage");
        Map<String,Object> usage = Json.object(m.get("usage"));
        closed(usage, "month", "events", "profiles");
        String month = Json.string(usage, "month");
        Results.protocol(month.matches("[0-9]{4}-[0-9]{2}"));
        int retention = (int) bounded(m, "event_retention_months", 1, 25);
        int maximum = (int) bounded(m, "retention_months_max", 1, 25);
        // The effective retention is the member's choice capped by the operator maximum.
        Results.protocol(retention <= maximum);
        return new CrmSettings(named(CrmSchemaMode.class, m.get("schema_mode")), retention, maximum,
            bounded(m, "monthly_event_quota", 1, MAXIMUM), bounded(m, "monthly_profile_quota", 1, MAXIMUM),
            bounded(m, "version", 0, MAXIMUM), new CrmUsage(month, Json.number(usage, "events"), Json.number(usage, "profiles")));
    }
    static CrmUsageReport usageReport(Map<String,Object> m) {
        closed(m, "usage", "limits");
        Map<String,Object> usage = Json.object(m.get("usage"));
        closed(usage, "month", "events", "new_profiles", "profiles", "retained_events", "estimated_storage_bytes");
        String month = Json.string(usage, "month");
        Results.protocol(month.matches("[0-9]{4}-[0-9]{2}"));
        Map<String,Object> limits = Json.object(m.get("limits"));
        closed(limits, "monthly_event_quota", "monthly_new_profile_quota", "profile_cap", "retention_months",
            "retention_months_max", "storage_cap_bytes");
        int retention = (int) bounded(limits, "retention_months", 1, 25);
        int maximum = (int) bounded(limits, "retention_months_max", 1, 25);
        Results.protocol(retention <= maximum);
        return new CrmUsageReport(
            new CrmUsageCounts(month, Json.number(usage, "events"), Json.number(usage, "new_profiles"),
                Json.number(usage, "profiles"), Json.number(usage, "retained_events"), Json.number(usage, "estimated_storage_bytes")),
            new CrmLimits(Json.number(limits, "monthly_event_quota"), Json.number(limits, "monthly_new_profile_quota"),
                Json.number(limits, "profile_cap"), retention, maximum, Json.number(limits, "storage_cap_bytes")));
    }
}
