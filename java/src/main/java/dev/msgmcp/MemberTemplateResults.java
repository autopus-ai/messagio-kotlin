package dev.msgmcp;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberTemplateModels.*;

/**
 * Projections for the template families. A member this client does not declare is ignored and never projected (forward compatibility). A missing
 * required member, an out-of-enum value or arithmetic that does not add up is a protocol
 * failure rather than a coerced value.
 */
final class MemberTemplateResults {
    private MemberTemplateResults() {}
    // Field-set gate: required members must be present; an undeclared member is ignored.
    static void fields(Map<String,Object> m, List<String> required, List<String> optional) {
        for (String key : required) Results.protocol(m.containsKey(key));
    }
    static String text(Map<String,Object> m, String key, int min, int max) {
        String value = Json.string(m, key);
        Results.protocol(value.length() >= min && value.length() <= max);
        return value;
    }
    static String optText(Map<String,Object> m, String key, int max) {
        return m.containsKey(key) ? text(m, key, 0, max) : null;
    }
    static long num(Map<String,Object> m, String key, long low, long high) {
        long value = Json.signedNumber(m, key);
        Results.protocol(value >= low && value <= high);
        return value;
    }
    private static Long optNum(Map<String,Object> m, String key, long low, long high) {
        return m.containsKey(key) ? Long.valueOf(num(m, key, low, high)) : null;
    }
    static boolean flag(Map<String,Object> m, String key) {
        Results.protocol(m.get(key) instanceof Boolean);
        return (Boolean) m.get(key);
    }
    static String member(Map<String,Object> m, String key, List<String> allowed) {
        String value = Json.string(m, key);
        Results.protocol(allowed.contains(value));
        return value;
    }
    /** An opaque provider object is verified as an object and deliberately not projected. */
    private static void opaque(Map<String,Object> m, String key) { Results.protocol(m.get(key) instanceof Map); }
    static List<Map<String,Object>> rows(Map<String,Object> m, String key, int max) {
        Results.protocol(m.get(key) instanceof List<?>);
        List<?> raw = (List<?>) m.get(key);
        Results.protocol(raw.size() <= max);
        List<Map<String,Object>> values = new ArrayList<>(raw.size());
        for (Object row : raw) values.add(Json.object(row));
        return List.copyOf(values);
    }
    private static List<String> strings(Map<String,Object> m, String key, int max, int length, boolean unique) {
        Results.protocol(m.get(key) instanceof List<?>);
        List<?> raw = (List<?>) m.get(key);
        Results.protocol(raw.size() <= max);
        List<String> values = new ArrayList<>(raw.size());
        for (Object item : raw) {
            Results.protocol(item instanceof String s && !s.isEmpty() && s.length() <= length);
            values.add((String) item);
        }
        Results.protocol(!unique || new LinkedHashSet<>(values).size() == values.size());
        return List.copyOf(values);
    }

    // RCS templates and common formats.
    private static RcsTemplateSummary summary(Map<String,Object> m, String brand, int idMax, int nameMax) {
        String id = text(m, "id", 1, idMax);
        Results.protocol(id.matches("[A-Za-z0-9][A-Za-z0-9_.:-]*") && Json.string(m, "brand_id").equals(brand));
        return new RcsTemplateSummary(id, text(m, "name", 1, nameMax), formId(m), brand,
            member(m, "status", RCS_STATUS), member(m, "approval_result", APPROVAL),
            optText(m, "group_id", 128), optText(m, "approval_reason", 2000), optText(m, "register_date", 128),
            optText(m, "approval_date", 128), optText(m, "update_date", 128), optText(m, "register_id", 128),
            optText(m, "update_id", 128));
    }
    private static String formId(Map<String,Object> m) {
        String value = text(m, "form_id", 1, 40);
        Results.protocol(value.matches("[A-Za-z0-9][A-Za-z0-9_.:-]*"));
        return value;
    }
    // offset and limit echo the canonical request, rows fit the page and the page arithmetic holds.
    private static long[] paging(Map<String,Object> m, int size, Integer offset, Integer limit) {
        long page = num(m, "offset", 0, 2147483647L);
        long rows = num(m, "limit", 1, 1000);
        long total = num(m, "total", 0, 9007199254740991L);
        Results.protocol((offset == null || page == offset) && (limit == null || rows == limit)
            && size <= rows && page + size <= total && (size > 0 || total == 0 || page >= total));
        return new long[] {page, rows, total};
    }
    static RcsTemplatePage templates(Map<String,Object> m, String brand, RcsTemplatePageQuery query) {
        fields(m, List.of("templates", "offset", "limit", "total"), List.of());
        List<Map<String,Object>> raw = rows(m, "templates", 1000);
        List<RcsTemplateSummary> values = new ArrayList<>(raw.size());
        for (Map<String,Object> row : raw) {
            fields(row, SUMMARY_REQUIRED, SUMMARY_OPTIONAL);
            values.add(summary(row, brand, 40, 40));
        }
        unique(values.stream().map(RcsTemplateSummary::id).toList());
        long[] page = paging(m, values.size(), query == null ? null : query.offset(), query == null ? null : query.limit());
        return new RcsTemplatePage(List.copyOf(values), page[0], page[1], page[2]);
    }
    static RcsCommonFormatPage commonFormats(Map<String,Object> m, RcsCommonFormatQuery query) {
        fields(m, List.of("formats", "offset", "limit", "total"), List.of());
        List<Map<String,Object>> raw = rows(m, "formats", 1000);
        List<RcsTemplateSummary> values = new ArrayList<>(raw.size());
        for (Map<String,Object> row : raw) {
            fields(row, SUMMARY_REQUIRED, SUMMARY_OPTIONAL);
            values.add(summary(row, "common", 128, 200));
        }
        unique(values.stream().map(RcsTemplateSummary::id).toList());
        long[] page = paging(m, values.size(), query == null ? null : query.offset(), query == null ? null : query.limit());
        return new RcsCommonFormatPage(List.copyOf(values), page[0], page[1], page[2]);
    }
    static void unique(List<String> v) { Results.protocol(new LinkedHashSet<>(v).size() == v.size()); }
    static RcsTemplateDetail detail(Map<String,Object> m, String brand, String id, int idMax, int nameMax, List<String> products) {
        fields(m, DETAIL_REQUIRED, concat(SUMMARY_OPTIONAL, List.of("input_text")));
        RcsTemplateSummary head = summary(m, brand, idMax, nameMax);
        Results.protocol(head.id().equals(id));
        opaque(m, "formatted_string");
        String product = products == null ? text(m, "product_code", 1, 32) : member(m, "product_code", products);
        List<RcsTemplateFormParam> params = params(m);
        List<RcsProviderFile> files = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "files", 1000)) files.add(providerFile(row, brand));
        unique(files.stream().map(RcsProviderFile::id).toList());
        return new RcsTemplateDetail(head.id(), head.name(), head.formId(), brand, head.status(),
            head.approvalResult(), head.groupId(), head.approvalReason(), head.registerDate(),
            head.approvalDate(), head.updateDate(), head.registerId(), head.updateId(), product,
            text(m, "spec", 1, 100), text(m, "card_type", 1, 100), optText(m, "input_text", 10000),
            guide(Json.object(m.get("guide_info"))), policy(Json.object(m.get("policy_info"))),
            params, List.copyOf(files), strings(m, "attributes", 10000, 200, true));
    }
    private static List<String> concat(List<String> left, List<String> right) {
        List<String> values = new ArrayList<>(left);
        values.addAll(right);
        return List.copyOf(values);
    }
    private static List<RcsTemplateFormParam> params(Map<String,Object> m) {
        List<RcsTemplateFormParam> values = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "params", 1000)) {
            fields(row, List.of("param", "mandatory", "type"), PARAM_OPTIONAL);
            String type = member(row, "type", List.of("string", "file", "button", "layout"));
            Results.protocol(!(type.equals("string") && row.containsKey("file_size"))
                && !(type.equals("file") && row.containsKey("str_size")));
            Boolean viewAllSet = row.containsKey("set_view_all") ? Boolean.valueOf(flag(row, "set_view_all")) : null;
            Long viewAll = optNum(row, "view_all", 1, 9007199254740991L);
            Results.protocol((viewAllSet == null || viewAllSet) && (viewAll == null || viewAllSet != null));
            String param = text(row, "param", 1, 80);
            values.add(new RcsTemplateFormParam(param, flag(row, "mandatory"), type,
                optText(row, "content_type", 100), optNum(row, "str_size", 1, 100000),
                optNum(row, "file_size", 1, 20971520), optText(row, "regex", 1024),
                row.containsKey("verification") ? strings(row, "verification", 32, 1024, false) : null,
                optNum(row, "image_width", 1, 16384), optNum(row, "image_height", 1, 16384),
                optText(row, "coupling_id", 100), optText(row, "input_text", 10000),
                optText(row, "relation_id", 80), viewAllSet, viewAll));
        }
        unique(values.stream().map(RcsTemplateFormParam::param).toList());
        return List.copyOf(values);
    }
    private static RcsProviderFile providerFile(Map<String,Object> m, String brand) {
        fields(m, List.of("id", "brand_id", "file_name", "width", "height"), List.of());
        String owner = text(m, "brand_id", 1, 128);
        Results.protocol(owner.equals(brand) || owner.equals("common"));
        long width = num(m, "width", 1, 16384), height = num(m, "height", 1, 16384);
        Results.protocol(width * height <= 100000000L);
        return new RcsProviderFile(text(m, "id", 1, 128), owner, text(m, "file_name", 1, 255), width, height);
    }
    private static RcsFormPolicy policy(Map<String,Object> m) {
        fields(m, List.of("buttons_allowed", "ad_header_allowed", "ad_body_allowed", "card_count",
            "max_title_size", "max_button_count", "max_description_size", "max_media_size"), List.of());
        return new RcsFormPolicy(flag(m, "buttons_allowed"), flag(m, "ad_header_allowed"), flag(m, "ad_body_allowed"),
            num(m, "card_count", 0, 1000), num(m, "max_title_size", 0, 100000), num(m, "max_button_count", 0, 1000),
            num(m, "max_description_size", 0, 100000), num(m, "max_media_size", 0, 2097152000L));
    }
    private static RcsFormGuide guide(Map<String,Object> m) {
        fields(m, List.of("max_line_count", "max_display_text", "max_description_size", "image_width", "image_height"),
            List.of("product_card_type", "release_date", "summary", "characters_per_line", "combinations"));
        if (m.containsKey("characters_per_line")) opaque(m, "characters_per_line");
        if (m.containsKey("combinations")) rows(m, "combinations", 10000);
        return new RcsFormGuide(num(m, "max_line_count", 0, 1000), num(m, "max_display_text", 0, 10000),
            num(m, "max_description_size", 0, 100000), num(m, "image_width", 0, 16384),
            num(m, "image_height", 0, 16384), optText(m, "product_card_type", 100),
            optText(m, "release_date", 64), optText(m, "summary", 10000));
    }

    // RCS forms.
    static RcsFormPage forms(Map<String,Object> m, RcsFormQuery query) {
        fields(m, List.of("forms", "offset", "limit", "total"), List.of());
        List<RcsFormSummary> values = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "forms", 1000)) {
            fields(row, FORM_REQUIRED, List.of("register_date", "update_date"));
            values.add(formSummary(row));
        }
        unique(values.stream().map(RcsFormSummary::id).toList());
        long[] page = paging(m, values.size(), query == null ? null : query.offset(), query == null ? null : query.limit());
        return new RcsFormPage(List.copyOf(values), page[0], page[1], page[2]);
    }
    private static RcsFormSummary formSummary(Map<String,Object> m) {
        String id = text(m, "id", 1, 40);
        Results.protocol(id.matches("[A-Za-z0-9][A-Za-z0-9_.:-]*"));
        return new RcsFormSummary(id, text(m, "name", 1, 200), text(m, "card_type", 1, 100),
            strings(m, "biz_conditions", 1000, 200, false), text(m, "biz_category", 0, 200),
            text(m, "biz_service", 0, 100), optText(m, "register_date", 128), optText(m, "update_date", 128));
    }
    static RcsFormDetail formDetail(Map<String,Object> m, String formId) {
        fields(m, concat(FORM_REQUIRED, List.of("product_code", "spec", "messagebase_info", "policy_info",
            "params", "formatted_string", "media", "guide_info", "detail_info")),
            List.of("register_date", "update_date"));
        RcsFormSummary head = formSummary(m);
        Results.protocol(head.id().equals(formId));
        opaque(m, "messagebase_info");
        opaque(m, "formatted_string");
        opaque(m, "detail_info");
        List<RcsFormLogo> media = new ArrayList<>();
        for (Map<String,Object> row : rows(m, "media", 1000)) media.add(logo(row));
        unique(media.stream().map(RcsFormLogo::id).toList());
        return new RcsFormDetail(head.id(), head.name(), head.cardType(), head.bizConditions(),
            head.bizCategory(), head.bizService(), head.registerDate(), head.updateDate(),
            text(m, "product_code", 1, 32), text(m, "spec", 1, 100), policy(Json.object(m.get("policy_info"))),
            params(m), List.copyOf(media), guide(Json.object(m.get("guide_info"))));
    }
    static RcsFormLogo logo(Map<String,Object> m) {
        fields(m, List.of("id", "file_name"), List.of("type_name", "width", "height"));
        return new RcsFormLogo(text(m, "id", 1, 128), text(m, "file_name", 1, 255),
            m.containsKey("type_name") ? member(m, "type_name", List.of("icon", "profile", "background")) : null,
            optNum(m, "width", 1, 16384), optNum(m, "height", 1, 16384));
    }

    // RCS operation attempts and file bindings.
    static RcsTemplateOperationAttempt attempt(Map<String,Object> m, String brand, String attemptId, boolean read) {
        fields(m, List.of("attempt_id", "status", "operation", "brand_id", "messagebase_ids", "replayed"), List.of("failure"));
        String id = text(m, "attempt_id", 1, 128);
        Results.protocol(id.matches("[A-Za-z0-9][A-Za-z0-9_-]*") && Json.string(m, "brand_id").equals(brand)
            && (attemptId == null || id.equals(attemptId)));
        String status = member(m, "status", List.of("UNKNOWN", "REJECTED", "SUCCEEDED"));
        String operation = member(m, "operation", OPERATIONS);
        boolean replayed = flag(m, "replayed");
        // An authoritative read always reports replayed; a fresh submission never reports REJECTED,
        // which the server returns through its error envelope instead.
        Results.protocol(read ? replayed : !status.equals("REJECTED"));
        String failure = m.containsKey("failure") ? member(m, "failure", FAILURES) : null;
        Results.protocol(status.equals("REJECTED") == (failure != null));
        List<String> ids = strings(m, "messagebase_ids", 1000, 40, true);
        int expected = status.equals("SUCCEEDED") ? (operation.equals("create_v1") ? -1 : 1) : 0;
        Results.protocol(expected == -1 ? !ids.isEmpty() : ids.size() == expected);
        return new RcsTemplateOperationAttempt(id, status, operation, brand, ids, replayed, failure);
    }
    static RcsTemplateFileBinding binding(Map<String,Object> m, String brand, String fileId, String status) {
        fields(m, List.of("id", "brand_id", "provider_file_id", "digest", "mime", "byte_count", "width",
            "height", "file_name", "status", "remote_deletion_claimed"), List.of());
        String id = text(m, "id", 1, 128);
        Results.protocol(id.equals(fileId) && Json.string(m, "brand_id").equals(brand)
            && !flag(m, "remote_deletion_claimed"));
        String digest = Json.string(m, "digest");
        Results.protocol(digest.matches("sha256:[0-9a-f]{64}"));
        long width = num(m, "width", 1, 16384), height = num(m, "height", 1, 16384);
        Results.protocol(width * height <= 100000000L);
        String current = member(m, "status", List.of("BOUND", "RETIRED"));
        Results.protocol(status == null || current.equals(status));
        return new RcsTemplateFileBinding(id, brand, text(m, "provider_file_id", 1, 128), digest,
            member(m, "mime", List.of("image/jpeg", "image/png")), num(m, "byte_count", 1, 20971520),
            width, height, text(m, "file_name", 1, 255), current, false);
    }

    // Request-side bounds: a path identity is validated against its declared grammar and an
    // omitted query key is simply not sent, so no page window or filter is ever invented.
    static String segment(String v, int max) {
        MsgmcpException.require(v != null && v.matches("[A-Za-z0-9][A-Za-z0-9_-]{0," + (max - 1) + "}"));
        return v;
    }
    /** A provider identity may carry dots and colons, so it is percent-encoded into the path. */
    static String providerSegment(String v, int max) {
        MsgmcpException.require(v != null && v.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0," + (max - 1) + "}"));
        return Inputs.segment(v);
    }
    // An omitted query key is simply not sent: no page window is invented on the caller's behalf.
    static void page(Map<String,String> values, Integer offset, Integer limit) {
        if (offset != null) { MsgmcpException.require(offset >= 0); values.put("offset", Integer.toString(offset)); }
        if (limit == null) return;
        MsgmcpException.require(limit >= 1 && limit <= 1000);
        values.put("limit", Integer.toString(limit));
    }
    static void choice(Map<String,String> values, String key, String value, List<String> allowed) {
        if (value == null) return;
        MsgmcpException.require(allowed.contains(value));
        values.put(key, value);
    }
    static void bounded(Map<String,String> values, String key, String value) {
        if (value == null) return;
        Inputs.bytes(value, 200, true);
        values.put(key, value);
    }
}
