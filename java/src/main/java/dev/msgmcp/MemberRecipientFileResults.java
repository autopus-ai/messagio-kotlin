package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberRecipientFileModels.*;

/**
 * Projections for head 82. An undeclared field is ignored; a national number where E.164 is declared,
 * a row count that disagrees with the rows, or a restoration that claims to be sendable while
 * naming a missing resource is a protocol failure rather than a value reinterpreted here.
 *
 * The last of those is the one invariant worth checking: a body that claimed a missing resource
 * was still sendable would be inviting a send against a resource that is gone.
 */
final class MemberRecipientFileResults {
    private MemberRecipientFileResults() {}
    private static final Set<String> FILE_FIELDS = Set.of("file_id", "parse_id", "channel",
        "byte_size", "content_digest", "original_name", "content_type", "uploaded_by",
        "uploaded_at", "expires_at", "row_count", "variable_columns");
    private static final Set<String> BYTES_FIELDS = Set.of("file_id", "original_name",
        "content_type", "content_digest", "content_base64");
    private static final Set<String> INPUT_FIELDS = Set.of("input_id", "parse_id", "file_id",
        "channel", "created_by", "created_at", "row_count", "resources");
    private static final Set<String> RESTORE_FIELDS = Set.of("restore_id", "restored_by",
        "restored_at", "row_count", "input", "recipients", "unavailable", "sendable");
    private static final Set<String> ROW_FIELDS = Set.of("ordinal", "recipient", "variables");
    private static final Set<String> MISSING_FIELDS = Set.of("kind", "id", "reason");
    static final Set<String> RESOURCE_KEYS = Set.of("kakao_group_id", "kakao_template_id",
        "kakao_fallback_id", "rcs_connection_id", "rcs_brand_id", "rcs_chatbot_id",
        "rcs_messagebase_id", "rcs_product_code", "rcs_fallback_id");

    private static String text(Map<String,Object> m, String key, int maximum) {
        String value = Json.string(m, key);
        Results.protocol(!value.isEmpty() && value.length() <= maximum);
        return value;
    }

    private static RecipientFileChannel channel(Map<String,Object> m) {
        String value = Json.string(m, "channel");
        for (RecipientFileChannel candidate : RecipientFileChannel.values())
            if (candidate.name().equals(value)) return candidate;
        throw MsgmcpException.protocol();
    }

    private static long rows(Map<String,Object> m, String key) {
        long value = Json.number(m, key);
        Results.protocol(value >= 1 && value <= 50000);
        return value;
    }

    private static String base64(Map<String,Object> m) {
        String value = Json.string(m, "content_base64");
        Results.protocol(value.length() >= 4 && value.length() <= 1398104);
        Results.protocol(value.length() % 4 == 0 && value.matches("[A-Za-z0-9+/]+={0,2}"));
        return value;
    }

    static RecipientFile file(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(FILE_FIELDS));
        long size = Json.number(m, "byte_size");
        Results.protocol(size >= 1 && size <= 1048576);
        String digest = Json.string(m, "content_digest");
        Results.protocol(digest.matches("[0-9a-f]{64}"));
        Object columns = m.get("variable_columns");
        Results.protocol(columns instanceof List<?> && ((List<?>) columns).size() <= 63);
        List<String> names = new ArrayList<>();
        for (Object column : (List<?>) columns) {
            Results.protocol(column instanceof String value && !value.isEmpty()
                && value.length() <= 128);
            names.add((String) column);
        }
        return new RecipientFile(text(m, "file_id", 64), text(m, "parse_id", 64), channel(m),
            size, digest, text(m, "original_name", 255),
            RecipientFileContentType.of(Json.string(m, "content_type")),
            text(m, "uploaded_by", 64), Results.timestamp(Json.string(m, "uploaded_at")),
            Results.timestamp(Json.string(m, "expires_at")), rows(m, "row_count"),
            List.copyOf(names));
    }

    static RecipientFileBytes bytes(Map<String,Object> m, String fileId) {
        Results.protocol(m.keySet().containsAll(BYTES_FIELDS));
        Results.protocol(fileId.equals(Json.string(m, "file_id")));
        String digest = Json.string(m, "content_digest");
        Results.protocol(digest.matches("[0-9a-f]{64}"));
        return new RecipientFileBytes(fileId, text(m, "original_name", 255),
            RecipientFileContentType.of(Json.string(m, "content_type")), digest, base64(m));
    }

    private static RecipientInputRequest resources(Map<String,Object> m) {
        Results.protocol(m.containsKey("parse_id") && m.containsKey("channel"));
        Map<String,String> named = new LinkedHashMap<>();
        for (String key : RESOURCE_KEYS)
            if (m.containsKey(key)) named.put(key, text(m, key, 128));
        return new RecipientInputRequest(text(m, "parse_id", 64), channel(m), named);
    }

    static RecipientInput input(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(INPUT_FIELDS));
        RecipientInputRequest named = resources(Json.object(m.get("resources")));
        String parse = text(m, "parse_id", 64);
        RecipientFileChannel channel = channel(m);
        // The input names the parse and channel it was composed from, so the two statements of
        // each must agree rather than one silently winning.
        Results.protocol(named.parseId().equals(parse) && named.channel() == channel);
        return new RecipientInput(text(m, "input_id", 64), parse, text(m, "file_id", 64),
            channel, text(m, "created_by", 64), Results.timestamp(Json.string(m, "created_at")),
            rows(m, "row_count"), named);
    }

    static RestoredInput restored(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(RESTORE_FIELDS));
        Object sendable = m.get("sendable");
        Results.protocol(sendable instanceof Boolean);
        Object rows = m.get("recipients");
        Results.protocol(rows instanceof List<?>);
        List<RecipientRow> recipients = new ArrayList<>();
        for (Object row : (List<?>) rows) recipients.add(row(Json.object(row)));
        Object gone = m.get("unavailable");
        Results.protocol(gone instanceof List<?>);
        List<UnavailableResource> missing = new ArrayList<>();
        for (Object row : (List<?>) gone) missing.add(missing(Json.object(row)));
        Results.protocol(!((Boolean) sendable) || missing.isEmpty());
        long count = rows(m, "row_count");
        Results.protocol(recipients.size() == count);
        return new RestoredInput(text(m, "restore_id", 64), text(m, "restored_by", 64),
            Results.timestamp(Json.string(m, "restored_at")), count,
            input(Json.object(m.get("input"))), List.copyOf(recipients), List.copyOf(missing),
            (Boolean) sendable);
    }

    private static RecipientRow row(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(ROW_FIELDS));
        String recipient = Json.string(m, "recipient");
        Results.protocol(recipient.matches("\\+[1-9][0-9]{7,14}"));
        Map<String,Object> variables = Json.object(m.get("variables"));
        Map<String,String> values = new LinkedHashMap<>();
        variables.forEach((key, value) -> {
            Results.protocol(value instanceof String text && text.length() <= 4096);
            values.put(key, (String) value);
        });
        return new RecipientRow(rows(m, "ordinal"), recipient, Map.copyOf(values));
    }

    private static UnavailableResource missing(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(MISSING_FIELDS));
        return new UnavailableResource(UnavailableKind.of(Json.string(m, "kind")),
            text(m, "id", 128), text(m, "reason", 200));
    }
}
