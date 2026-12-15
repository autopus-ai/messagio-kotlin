package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Public types for head 108's member CRM rows (CRM01-CRM33 and CRM36, contracts/v1/crm.schema.json).
 *
 * TWO ANSWERS CARRY A SECRET AND NOTHING READS ONE BACK. {@link CrmIngestKeyCreated} holds the
 * {@code msk_ev_} secret of a SECRET ingest key and {@link CrmIdentitySecretCreated} holds a
 * rotated identity-token secret; both redact it from {@code toString} so a logged answer does
 * not leak it. Every closed vocabulary is an enum, so a value outside the contract can neither
 * be sent nor silently received.
 */
public final class MemberCrmModels {
    private MemberCrmModels() {}

    /** The eight tag colours; the wire spelling is the lower-case name. */
    public enum CrmTagColor {
        GRAY, RED, ORANGE, YELLOW, GREEN, BLUE, PURPLE, PINK;
        public String wire() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public enum CrmRowState { ACTIVE, DELETED }
    public enum CrmLinkState { ACTIVE, REMOVED }
    public enum CrmIngestKeyKind { SECRET, PUBLISHABLE }
    public enum CrmKeyState { ACTIVE, REVOKED }
    public enum CrmSecretState { ACTIVE, RETIRING, REVOKED }
    public enum CrmAttributeType { STRING, NUMBER, BOOL, DATE }
    public enum CrmPiiClass { NONE, PERSONAL }
    public enum CrmAttributeState { ACTIVE, ARCHIVED }
    public enum CrmAttributeSource { CONSOLE, AUTO }
    public enum CrmEventNameState { ACTIVE, BLOCKED }
    public enum CrmPropertyType { STRING, NUMBER, BOOL }
    public enum CrmSchemaMode { AUTO, STRICT }

    public record CrmTag(String id, String name, CrmTagColor color, CrmRowState state, long version,
        Instant createdAt, Instant updatedAt) {}
    /** CRM02's request. */
    public record CrmTagInput(String name, CrmTagColor color) {}
    /** CRM03's request: the version the caller read and at least one change. */
    public record CrmTagPatch(long expectedVersion, String name, CrmTagColor color) {}
    public record CrmContactTag(String contactId, String tagId, CrmLinkState state, long version) {}

    /**
     * A saved segment. The condition is the server's AST of ids, enums, dates and integers; it
     * is kept as parsed JSON because the server alone decides whether a tree is valid.
     */
    public record CrmSegment(String id, String name, Map<String,Object> condition,
        int conditionVersion, CrmRowState state, long version, Instant createdAt, Instant updatedAt) {
        public CrmSegment { condition = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(condition)); }
    }
    public record CrmSegmentInput(String name, Map<String,Object> condition) {}
    public record CrmSegmentPatch(long expectedVersion, String name, Map<String,Object> condition) {}
    /** CRM13's answer: capped means at least 5000, never an exact figure. */
    public record CrmSegmentCount(int count, boolean capped) {}

    /** An ingest key. Only a publishable key carries its public {@code pk_} id. */
    public record CrmIngestKey(String id, CrmIngestKeyKind kind, String name, String publishableKey,
        CrmKeyState state, List<String> allowedOrigins, List<String> allowedAppIds, int ratePerSec,
        int burst, Instant lastUsedAt, long version, Instant createdAt) {
        public CrmIngestKey {
            allowedOrigins = List.copyOf(allowedOrigins);
            allowedAppIds = List.copyOf(allowedAppIds);
        }
    }
    /** CRM15's request; a null optional component is not sent and the server default applies. */
    public record CrmIngestKeyInput(CrmIngestKeyKind kind, String name, List<String> allowedOrigins,
        List<String> allowedAppIds, Integer ratePerSec, Integer burst) {}
    /** CRM16's request: the version the caller read and at least one change. */
    public record CrmIngestKeyPatch(long expectedVersion, String name, List<String> allowedOrigins,
        List<String> allowedAppIds, Integer ratePerSec, Integer burst) {}
    /** CRM15's answer: the secret exists for a SECRET key only, shown this once. */
    public record CrmIngestKeyCreated(CrmIngestKey key, String secret) {
        @Override public String toString() {
            return "CrmIngestKeyCreated[key=" + key + ", secret=" + (secret == null ? "null" : "redacted") + "]";
        }
    }

    public record CrmIdentitySecret(String kid, CrmSecretState state, Instant createdAt, Instant updatedAt) {}
    /** CRM19's answer. The previous ACTIVE secret keeps verifying as RETIRING. */
    public record CrmIdentitySecretCreated(String kid, String secret) {
        @Override public String toString() { return "CrmIdentitySecretCreated[kid=" + kid + ", secret=redacted]"; }
    }

    /** displayName and description are the console label and note, null when none is set. */
    public record CrmAttribute(String key, CrmAttributeType type, CrmPiiClass piiClass,
        CrmAttributeState state, String displayName, String description, CrmAttributeSource createdSource,
        long version, Instant createdAt) {}
    /** CRM22's request; a null component is not sent, and a null PII class stores NONE. */
    public record CrmAttributeInput(String key, CrmAttributeType type, CrmPiiClass piiClass,
        String displayName, String description) {
        public CrmAttributeInput(String key, CrmAttributeType type, CrmPiiClass piiClass) {
            this(key, type, piiClass, null, null);
        }
    }
    /** CRM23's request. The key and type are immutable; an empty label clears it. */
    public record CrmAttributePatch(long expectedVersion, CrmAttributeState state, CrmPiiClass piiClass,
        String displayName, String description) {
        public CrmAttributePatch(long expectedVersion, CrmAttributeState state, CrmPiiClass piiClass) {
            this(expectedVersion, state, piiClass, null, null);
        }
    }

    /** INGEST when a secret-key event registered the name, CONSOLE when a member did (CRM36). */
    public enum CrmRegisteredSource { INGEST, CONSOLE }
    /**
     * A registered event name. The name is immutable: events, rollups, segment conditions and
     * automation triggers refer to it, so a rename would silently change what they mean.
     */
    public record CrmEventName(int id, String name, CrmEventNameState state, String displayName,
        String description, CrmRegisteredSource registeredSource, Map<String,CrmPropertyType> propertySchema,
        long version, Instant firstSeenAt, Instant lastSeenAt) {
        public CrmEventName { propertySchema = Map.copyOf(propertySchema); }
    }
    /** CRM36's request: a name the ingest rule admits, with an optional label and schema. */
    public record CrmEventNameInput(String name, String displayName, String description,
        Map<String,CrmPropertyType> propertySchema) {}
    /**
     * CRM25's request. Changing a registered property's type is 409 crm_property_in_use while a
     * stored event carries it; an empty label clears it. The name cannot change.
     */
    public record CrmEventNamePatch(long expectedVersion, CrmEventNameState state,
        Map<String,CrmPropertyType> propertySchema, String displayName, String description) {
        public CrmEventNamePatch(long expectedVersion, CrmEventNameState state, Map<String,CrmPropertyType> propertySchema) {
            this(expectedVersion, state, propertySchema, null, null);
        }
    }

    /** CRM29's answer: erasure was accepted and runs in the background. */
    public record CrmProfileErasure(String state) {}

    public record CrmUsage(String month, long events, long profiles) {}
    /**
     * When either monthly quota is spent, ingest answers 429 crm_quota_exceeded. The retention is
     * the member's choice capped by the operator's retentionMonthsMax.
     */
    public record CrmSettings(CrmSchemaMode schemaMode, int eventRetentionMonths, int retentionMonthsMax,
        long monthlyEventQuota, long monthlyProfileQuota, long version, CrmUsage usage) {}

    /** CRM33's usage: estimatedStorageBytes is retainedEvents x 600 + profiles x 1024. */
    public record CrmUsageCounts(String month, long events, long newProfiles, long profiles,
        long retainedEvents, long estimatedStorageBytes) {}
    /** The effective limits: the operator's override, or the platform default. */
    public record CrmLimits(long monthlyEventQuota, long monthlyNewProfileQuota, long profileCap,
        int retentionMonths, int retentionMonthsMax, long storageCapBytes) {}
    /** A reached limit blocks ingest and is never charged; only an operator changes limits. */
    public record CrmUsageReport(CrmUsageCounts usage, CrmLimits limits) {}
    /** CRM31's request. Settings begin at version 0, so a first edit names 0. */
    public record CrmSettingsPatch(long expectedVersion, CrmSchemaMode schemaMode, Integer eventRetentionMonths) {}

    public enum CrmSendSourceKind { RESERVATION, BRAND_GROUP, ALIMTALK_GROUP, RCS_GROUP }
    /**
     * One CRM32 send addressed to a contact. status is the message status: ACCEPTED means the
     * platform accepted the message for sending (접수), never that it was delivered. channel is
     * sms, lms, mms, alimtalk, brand or rcs, and null for a reservation ordinal that never became
     * a message, whose status is then its item state (pending, failed, cancelled).
     */
    public record CrmContactSend(CrmSendSourceKind sourceKind, String sourceId, long ordinal, String channel,
        String status, Instant acceptedAt, Instant createdAt) {}
    /** Newest first, 50 per page; nextCursor is null on the last page. */
    public record CrmContactSendPage(List<CrmContactSend> sends, String nextCursor) {
        public CrmContactSendPage { sends = List.copyOf(sends); }
    }
}
