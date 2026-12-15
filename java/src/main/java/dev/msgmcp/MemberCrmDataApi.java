package dev.msgmcp;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberCrmModels.*;

/**
 * Head 108's member customer-data rows: ingest keys, identity-token secrets, the attribute and
 * event-name registries, profile erasure and the workspace settings. Keys, secrets, erasure and
 * the settings write are OWNER/ADMIN. Only the event-name registration (CRM36) declares an
 * Idempotency-Key; the usage read (CRM33) reports this month against the workspace limits.
 *
 * A KEY OR SECRET IS ANSWERED ONCE. {@link #createIngestKey} returns the {@code msk_ev_} secret
 * of a SECRET key and {@link #rotateIdentitySecret} the new identity secret; no read returns
 * either again, so a lost one is replaced rather than read back.
 *
 * THE EVENT EXPLORER (CRM26), THE PROFILE READ (CRM27) AND THE EXPORT (CRM28) ARE NOT HERE.
 * Their answers carry customer-sent event properties and NUMBER attributes the server writes as
 * {@code numeric(20,6)} decimals, and this client's JSON codec refuses every non-integral number
 * by design, so those reads would fail on ordinary data. Use the TypeScript client or the
 * console for them; erasure (CRM29) answers only its accepted state and is reachable here.
 */
public final class MemberCrmDataApi {
    private static final int BODY_BYTES = 8192;
    private final MemberRoutes routes;
    MemberCrmDataApi(MemberRoutes routes) { this.routes = routes; }

    private String path(String suffix) { return routes.v1("/crm" + suffix); }
    private Map<String,Object> send(String url, String method, Map<String,Object> body, int status) {
        String text = body == null ? null : Json.write(body);
        return routes.accept(url, method, text, null, text == null ? 0 : BODY_BYTES, status).body();
    }
    private String key(String id) {
        MsgmcpException.require(id != null && id.matches(MemberCrmResults.KEY_ID));
        return path("/ingest-keys/" + id);
    }

    /** CRM14 */
    public List<CrmIngestKey> listIngestKeys() {
        return MemberCrmResults.list(routes.read(path("/ingest-keys")), "keys", MemberCrmResults::ingestKey);
    }
    /** CRM15 (OWNER/ADMIN). The secret of a SECRET key is in this answer only. */
    public CrmIngestKeyCreated createIngestKey(CrmIngestKeyInput input) {
        MsgmcpException.require(input != null && input.kind() != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("kind", input.kind().name());
        body.put("name", name(input.name()));
        keyFields(body, input.allowedOrigins(), input.allowedAppIds(), input.ratePerSec(), input.burst());
        return MemberCrmResults.ingestKeyCreated(send(path("/ingest-keys"), "POST", body, 201));
    }
    /** CRM16 (OWNER/ADMIN): at least one change at the version the caller read. */
    public CrmIngestKey updateIngestKey(String id, CrmIngestKeyPatch patch) {
        String url = key(id);
        MsgmcpException.require(patch != null && MemberCrmResults.version(patch.expectedVersion()));
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.name() != null) body.put("name", name(patch.name()));
        keyFields(body, patch.allowedOrigins(), patch.allowedAppIds(), patch.ratePerSec(), patch.burst());
        MsgmcpException.require(body.size() >= 2);
        CrmIngestKey key = MemberCrmResults.ingestKey(send(url, "PATCH", body, 200));
        Results.protocol(key.id().equals(id));
        return key;
    }
    /** CRM17 (OWNER/ADMIN). Revocation is terminal. */
    public void revokeIngestKey(String id) { routes.remove(key(id), "DELETE", null, null); }
    /** CRM18 */
    public List<CrmIdentitySecret> listIdentitySecrets() {
        return MemberCrmResults.list(routes.read(path("/identity-secrets")), "secrets", MemberCrmResults::identitySecret);
    }
    /** CRM19 (OWNER/ADMIN), bodyless. The previous ACTIVE secret keeps verifying as RETIRING. */
    public CrmIdentitySecretCreated rotateIdentitySecret() {
        return MemberCrmResults.identitySecretCreated(send(path("/identity-secrets:rotate"), "POST", null, 201));
    }
    /** CRM20 (OWNER/ADMIN) */
    public void revokeIdentitySecret(String kid) {
        MsgmcpException.require(kid != null && kid.matches(MemberCrmResults.KID));
        routes.remove(path("/identity-secrets/" + kid), "DELETE", null, null);
    }
    /** CRM21 */
    public List<CrmAttribute> listAttributes() {
        return MemberCrmResults.list(routes.read(path("/attributes")), "attributes", MemberCrmRegistryResults::attribute);
    }
    /** CRM22. The reserved identity keys are refused here as the contract refuses them. */
    public CrmAttribute createAttribute(CrmAttributeInput input) {
        Map<String,Object> body = MemberCrmRegistryBodies.attributeCreate(input);
        return MemberCrmRegistryResults.attribute(send(path("/attributes"), "POST", body, 201));
    }
    /** CRM23. The key and type are immutable; an empty display name or description clears it. */
    public CrmAttribute updateAttribute(String key, CrmAttributePatch patch) {
        MsgmcpException.require(key != null && key.matches(MemberCrmResults.ATTRIBUTE_KEY));
        Map<String,Object> body = MemberCrmRegistryBodies.attributePatch(patch);
        CrmAttribute attribute = MemberCrmRegistryResults.attribute(send(path("/attributes/" + key), "PATCH", body, 200));
        Results.protocol(attribute.key().equals(key));
        return attribute;
    }
    /** CRM24 */
    public List<CrmEventName> listEventNames() {
        return MemberCrmResults.list(routes.read(path("/event-names")), "event_names", MemberCrmRegistryResults::eventName);
    }
    /**
     * CRM36. Registers a name ahead of ingest, so browsers and apps (whose publishable keys may
     * not register names) can send it. The name is immutable once registered: an existing name
     * is 409 crm_duplicate and the 500-name cap 409 crm_limit_reached. The caller's own key is
     * required.
     */
    public CrmEventName createEventName(CrmEventNameInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        String text = Json.write(MemberCrmRegistryBodies.eventNameCreate(input));
        return MemberCrmRegistryResults.eventName(
            routes.accept(path("/event-names"), "POST", text, idempotencyKey, BODY_BYTES, 201).body());
    }
    /**
     * CRM25. Blocking a name drops its future events at ingest; past events stay readable. A
     * registered property's type cannot change while a stored event carries it (409
     * crm_property_in_use), and the name cannot change: register a new one and block the old.
     */
    public CrmEventName updateEventName(int nameId, CrmEventNamePatch patch) {
        MsgmcpException.require(nameId >= 1 && nameId <= 500);
        Map<String,Object> body = MemberCrmRegistryBodies.eventNamePatch(patch);
        CrmEventName name = MemberCrmRegistryResults.eventName(send(path("/event-names/" + nameId), "PATCH", body, 200));
        Results.protocol(name.id() == nameId);
        return name;
    }
    /** CRM29 (OWNER/ADMIN). Erasure is accepted, runs in the background and cannot be undone. */
    public CrmProfileErasure deleteProfile(String profileId) {
        MsgmcpException.require(profileId != null && MemberResults.identifier(profileId));
        return MemberCrmResults.erasure(send(path("/profiles/" + profileId), "DELETE", null, 202));
    }
    /** CRM30 */
    public CrmSettings settings() { return MemberCrmRegistryResults.settings(routes.read(path("/settings"))); }
    /** CRM31 (OWNER/ADMIN). Settings begin at version 0, so a first edit names 0. */
    public CrmSettings updateSettings(CrmSettingsPatch patch) {
        MsgmcpException.require(patch != null && patch.expectedVersion() >= 0);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", patch.expectedVersion());
        if (patch.schemaMode() != null) body.put("schema_mode", patch.schemaMode().name());
        if (patch.eventRetentionMonths() != null) {
            MsgmcpException.require(patch.eventRetentionMonths() >= 1 && patch.eventRetentionMonths() <= 25);
            body.put("event_retention_months", patch.eventRetentionMonths());
        }
        MsgmcpException.require(body.size() >= 2);
        return MemberCrmRegistryResults.settings(send(path("/settings"), "PATCH", body, 200));
    }
    /**
     * CRM33: this month's usage against the effective limits (the operator's override or the
     * platform default). A reached limit blocks ingest and is never charged; members cannot
     * change the limits. Every figure is a long, since the storage cap may reach 10^13 bytes.
     */
    public CrmUsageReport usage() { return MemberCrmRegistryResults.usageReport(routes.read(path("/usage"))); }

    /**
     * CRM32: a contact's sends, newest first, 50 per page. Pass null for the first page and the
     * previous page's nextCursor for the next one. The page carries only integers and strings,
     * so unlike the explorer it is reachable from this client.
     */
    public CrmContactSendPage listContactSends(String contactId, String cursor) {
        MsgmcpException.require(contactId != null && MemberResults.identifier(contactId));
        MsgmcpException.require(cursor == null || cursor.matches(MemberCrmResults.SEND_CURSOR));
        String query = cursor == null ? "" : "?cursor=" + cursor;
        return MemberCrmResults.sendPage(routes.read(path("/contacts/" + contactId + "/sends" + query)));
    }

    private static String name(String value) {
        MsgmcpException.require(MemberCrmResults.name(value));
        return value;
    }
    private static void keyFields(Map<String,Object> body, List<String> origins, List<String> appIds,
            Integer rate, Integer burst) {
        if (origins != null) body.put("allowed_origins", unique(origins));
        if (appIds != null) body.put("allowed_app_ids", unique(appIds));
        if (rate != null) body.put("rate_per_sec", bounded(rate));
        if (burst != null) body.put("burst", bounded(burst));
    }
    private static List<String> unique(List<String> values) {
        MsgmcpException.require(values.size() <= 20 && values.stream().allMatch(value ->
            value != null && !value.isEmpty() && value.length() <= 255) && new HashSet<>(values).size() == values.size());
        return List.copyOf(values);
    }
    private static int bounded(int value) {
        MsgmcpException.require(value >= 1 && value <= 500);
        return value;
    }
}
