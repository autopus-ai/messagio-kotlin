package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberCrmModels.*;

/**
 * Projections for head 108. A member this client does not declare is ignored and never projected (forward compatibility). A missing field is a
 * protocol failure, and so is an answer that breaks an invariant the store keeps: a secret key with a public id, or a capped count below the cap.
 */
final class MemberCrmResults {
    private MemberCrmResults() {}
    static final String TAG_ID = "tag_[0-9a-f]{32}";
    static final String SEGMENT_ID = "seg_[0-9a-f]{32}";
    static final String KEY_ID = "[0-9a-f]{32}";
    static final String KID = "ik_[0-9a-f]{16}";
    static final String ATTRIBUTE_KEY = "[a-z][a-z0-9_]{0,39}";
    static final String PROPERTY = "[A-Za-z0-9_.:-]{1,64}";
    private static final long MAXIMUM = 9007199254740991L;

    static boolean version(long value) { return value >= 1 && value <= MAXIMUM; }
    /** One to 64 characters, counted as code points like JSON Schema counts them. */
    static boolean name(String value) {
        return value != null && !value.isEmpty() && value.codePointCount(0, value.length()) <= 64;
    }
    /** A condition object of at most 16 members whose JSON stays within the 4 KiB stored. */
    static boolean condition(Map<String,Object> value) {
        return value != null && value.size() <= 16
            && Json.write(value).getBytes(StandardCharsets.UTF_8).length <= 4096;
    }

    static void closed(Map<String,Object> m, String... fields) {
        Results.protocol(m.keySet().containsAll(Set.of(fields)));
    }
    static <E extends Enum<E>> E named(Class<E> type, Object value) {
        Results.protocol(value instanceof String);
        for (E one : type.getEnumConstants()) if (one.name().equals(value)) return one;
        throw MsgmcpException.protocol();
    }
    static Instant at(Map<String,Object> m, String key) { return Results.instant(Json.string(m, key)); }
    static Instant optionalAt(Object value) {
        if (value == null) return null;
        Results.protocol(value instanceof String);
        return Results.instant((String) value);
    }
    static long bounded(Map<String,Object> m, String key, long minimum, long maximum) {
        long value = Json.number(m, key);
        Results.protocol(value >= minimum && value <= maximum);
        return value;
    }
    /** The rows of a single-member list answer, each projected. */
    static <T> List<T> list(Map<String,Object> m, String member, java.util.function.Function<Object,T> item) {
        closed(m, member);
        Results.protocol(m.get(member) instanceof List<?>);
        List<T> out = new ArrayList<>();
        for (Object one : (List<?>) m.get(member)) out.add(item.apply(one));
        return List.copyOf(out);
    }
    private static List<String> strings(Object value) {
        Results.protocol(value instanceof List<?> rows && rows.size() <= 20);
        List<String> out = new ArrayList<>();
        for (Object one : (List<?>) value) {
            Results.protocol(one instanceof String text && !text.isEmpty() && text.length() <= 255);
            out.add((String) one);
        }
        return out;
    }

    static CrmTag tag(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "id", "name", "color", "state", "version", "created_at", "updated_at");
        String id = Json.string(m, "id");
        String name = Json.string(m, "name");
        long version = Json.number(m, "version");
        Results.protocol(id.matches(TAG_ID) && name(name) && version(version));
        CrmTagColor color = null;
        for (CrmTagColor one : CrmTagColor.values()) if (one.wire().equals(m.get("color"))) color = one;
        Results.protocol(color != null);
        return new CrmTag(id, name, color, named(CrmRowState.class, m.get("state")), version,
            at(m, "created_at"), at(m, "updated_at"));
    }
    static CrmContactTag contactTag(Map<String,Object> m, String contactId, String tagId) {
        closed(m, "contact_id", "tag_id", "state", "version");
        // The answer names the very pair that was addressed; another pair is not this write.
        Results.protocol(contactId.equals(m.get("contact_id")) && tagId.equals(m.get("tag_id")));
        long version = Json.number(m, "version");
        Results.protocol(version(version));
        return new CrmContactTag(contactId, tagId, named(CrmLinkState.class, m.get("state")), version);
    }
    static CrmSegment segment(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "id", "name", "condition", "condition_version", "state", "version", "created_at", "updated_at");
        String id = Json.string(m, "id");
        String name = Json.string(m, "name");
        long version = Json.number(m, "version");
        long conditionVersion = Json.number(m, "condition_version");
        Results.protocol(id.matches(SEGMENT_ID) && name(name) && version(version)
            && (conditionVersion == 1 || conditionVersion == 2));
        Map<String,Object> condition = Json.object(m.get("condition"));
        Results.protocol(condition(condition));
        return new CrmSegment(id, name, condition, (int) conditionVersion,
            named(CrmRowState.class, m.get("state")), version, at(m, "created_at"), at(m, "updated_at"));
    }
    static CrmSegmentCount count(Map<String,Object> m) {
        closed(m, "count", "capped");
        long count = bounded(m, "count", 0, 5000);
        Results.protocol(m.get("capped") instanceof Boolean);
        boolean capped = (Boolean) m.get("capped");
        // A capped answer is the ceiling itself; a smaller one would claim a bound it is not.
        Results.protocol(!capped || count == 5000);
        return new CrmSegmentCount((int) count, capped);
    }

    static CrmIngestKey ingestKey(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "id", "kind", "name", "publishable_key", "state", "allowed_origins", "allowed_app_ids",
            "rate_per_sec", "burst", "last_used_at", "version", "created_at");
        String id = Json.string(m, "id");
        String name = Json.string(m, "name");
        long version = Json.number(m, "version");
        Results.protocol(id.matches(KEY_ID) && name(name) && version(version));
        CrmIngestKeyKind kind = named(CrmIngestKeyKind.class, m.get("kind"));
        Object publishable = m.get("publishable_key");
        Results.protocol(kind == CrmIngestKeyKind.PUBLISHABLE ? ("pk_" + id).equals(publishable) : publishable == null);
        return new CrmIngestKey(id, kind, name, (String) publishable, named(CrmKeyState.class, m.get("state")),
            strings(m.get("allowed_origins")), strings(m.get("allowed_app_ids")),
            (int) bounded(m, "rate_per_sec", 1, 500), (int) bounded(m, "burst", 1, 500),
            optionalAt(m.get("last_used_at")), version, at(m, "created_at"));
    }
    static CrmIngestKeyCreated ingestKeyCreated(Map<String,Object> m) {
        closed(m, "key", "secret");
        CrmIngestKey key = ingestKey(m.get("key"));
        Object secret = m.get("secret");
        Results.protocol(key.kind() == CrmIngestKeyKind.SECRET
            ? secret instanceof String text && text.matches("msk_ev_" + key.id() + "\\.[A-Za-z0-9_-]{43}")
            : secret == null);
        return new CrmIngestKeyCreated(key, (String) secret);
    }
    static CrmIdentitySecret identitySecret(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "kid", "state", "created_at", "updated_at");
        String kid = Json.string(m, "kid");
        Results.protocol(kid.matches(KID));
        return new CrmIdentitySecret(kid, named(CrmSecretState.class, m.get("state")),
            at(m, "created_at"), at(m, "updated_at"));
    }
    static CrmIdentitySecretCreated identitySecretCreated(Map<String,Object> m) {
        closed(m, "kid", "secret");
        String kid = Json.string(m, "kid");
        String secret = Json.string(m, "secret");
        Results.protocol(kid.matches(KID) && secret.matches("msk_id_[A-Za-z0-9_-]{43}"));
        return new CrmIdentitySecretCreated(kid, secret);
    }

    static CrmProfileErasure erasure(Map<String,Object> m) {
        closed(m, "state");
        Results.protocol("ERASING".equals(m.get("state")));
        return new CrmProfileErasure("ERASING");
    }

    static final String SEND_CURSOR = "[A-Za-z0-9_-]{1,700}";
    private static final Set<String> CHANNELS = Set.of("sms", "lms", "mms", "alimtalk", "brand", "rcs");
    static CrmContactSend contactSend(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, "source_kind", "source_id", "ordinal", "channel", "status", "accepted_at", "created_at");
        String sourceId = Json.string(m, "source_id");
        String status = Json.string(m, "status");
        Object channel = m.get("channel");
        Results.protocol(!sourceId.isEmpty() && !status.isEmpty());
        Results.protocol(channel == null || channel instanceof String text && CHANNELS.contains(text));
        return new CrmContactSend(named(CrmSendSourceKind.class, m.get("source_kind")), sourceId,
            bounded(m, "ordinal", 1, MAXIMUM), (String) channel, status, optionalAt(m.get("accepted_at")), at(m, "created_at"));
    }
    static CrmContactSendPage sendPage(Map<String,Object> m) {
        closed(m, "sends", "next_cursor");
        Object cursor = m.get("next_cursor");
        Results.protocol(m.get("sends") instanceof List<?> rows && rows.size() <= 50);
        Results.protocol(cursor == null || cursor instanceof String text && text.matches(SEND_CURSOR));
        List<CrmContactSend> sends = new ArrayList<>();
        for (Object one : (List<?>) m.get("sends")) sends.add(contactSend(one));
        return new CrmContactSendPage(sends, (String) cursor);
    }
}
