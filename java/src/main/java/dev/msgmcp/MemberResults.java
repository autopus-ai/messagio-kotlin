package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.Models.*;

/**
 * Projections for the member-session routes. A missing required field, a wrong type or an
 * unknown enum value is a protocol failure; a field this client does not declare is ignored.
 */
final class MemberResults {
    private MemberResults() {}
    private static final List<String> SUPPORT_STATES = List.of("STANDBY", "IN_PROGRESS", "FINISHED");
    private static final Set<String> SCOPES = Set.of("", "ADVERTISING", "ALL");
    private static final Set<String> CODES = Set.of("", "report_restricted_advertising",
        "report_restricted_all_sends");
    private static final Set<String> COUNTED_TYPES = Set.of("ILLEGAL_SPAM", "NUMBER_FORGERY",
        "OTHER");
    private static final Set<String> COMPLIANCE_REQUIRED = Set.of("required", "complete",
        "enforced", "stage");
    private static final Set<String> COMPLIANCE_FIELDS = Set.of("required", "complete",
        "enforced", "stage", "missing");
    static boolean identifier(String value) { return value.matches("[a-zA-Z0-9_-]{1,128}"); }
    static Map<String,String> pageValues(Integer limit, String position, String name, boolean opaque) {
        Map<String,String> values = new LinkedHashMap<>();
        if (limit != null) {
            MsgmcpException.require(limit >= 1 && limit <= 100);
            values.put("limit", Integer.toString(limit));
        }
        if (position != null) {
            MsgmcpException.require(opaque ? position.matches("[a-zA-Z0-9_-]{1,2048}") : identifier(position));
            values.put(name, position);
        }
        return values;
    }
    /** The caller's expected version, as the CAS body the member routes declare. */
    static String expectedVersionBody(long value) {
        MsgmcpException.require(value >= 1 && value <= 9007199254740991L);
        return Json.write(Map.of("expected_version", value));
    }
    static KakaoGroupAssignment assignment(Map<String,Object> m, String profileId, String groupId) {
        String id = Json.string(m,"id"), profile = Json.string(m,"profile_id"), group = Json.string(m,"group_id");
        String state = Json.string(m,"state");
        long version = Json.number(m,"version");
        Results.protocol(identifier(id) && profile.equals(profileId) && identifier(group)
            && (groupId == null || group.equals(groupId))
            && (state.equals("ACTIVE") || state.equals("RELEASED")) && version > 0);
        Instant created = Results.instant(Json.string(m,"created_at"));
        Instant updated = Results.instant(Json.string(m,"updated_at"));
        return new KakaoGroupAssignment(id, profile, group, state, version, created, updated);
    }
    static KakaoGroupAssignmentPage assignments(Map<String,Object> m, String profileId, KakaoGroupAssignmentQuery query) {
        Results.protocol(m.get("assignments") instanceof List<?>);
        List<?> rows = (List<?>)m.get("assignments");
        int limit = query == null || query.limit() == null ? 20 : query.limit();
        String next = Json.string(m,"next_after_group_id");
        Results.protocol(rows.size() <= limit && (next.isEmpty() || identifier(next)));
        Set<String> groups = new LinkedHashSet<>();
        List<KakaoGroupAssignment> items = rows.stream()
            .map(row -> assignment(Json.object(row), profileId, null)).toList();
        for (KakaoGroupAssignment item : items) Results.protocol(groups.add(item.groupId()));
        return new KakaoGroupAssignmentPage(items, next);
    }
    /**
     * One row of the stored-instrument family. The kind decides which single field the row
     * projects: a card never reads a bank code, and an account never reads a card company.
     */
    static PaymentMethod paymentMethod(Map<String,Object> m, String expectedId) {
        String id = Json.string(m,"id"), role = Json.string(m,"role"), kind = Json.string(m,"kind");
        String masked = Json.string(m,"masked_number");
        long version = Json.number(m,"version");
        Results.protocol(id.matches("[!-~]{1,128}") && (expectedId == null || id.equals(expectedId))
            && (role.equals("PRIMARY") || role.equals("SECONDARY"))
            && masked.matches("[0-9*-]{8,32}")
            && version > 0 && m.get("verification_warning") instanceof Boolean);
        Instant registered = Results.instant(Json.string(m,"registered_at"));
        boolean warning = (Boolean)m.get("verification_warning");
        if (kind.equals("ACCOUNT")) {
            String bank = Json.string(m,"bank_code");
            // The registration is the authentication: an account has no probe debit to warn
            // about, and the bank code is the provider's three-digit institution code.
            Results.protocol(bank.matches("[0-9]{3}") && !warning);
            return new AccountInstrument(id, role, bank, masked, registered, version);
        }
        Results.protocol(kind.equals("CARD"));
        String company = Json.string(m,"card_company");
        Results.protocol(!company.isEmpty() && company.length() <= 64);
        return new CardInstrument(id, role, company, masked, registered, version, warning);
    }
    static PaymentMethodList paymentMethods(Map<String,Object> m) {
        Results.protocol(m.get("methods") instanceof List<?>);
        List<?> rows = (List<?>)m.get("methods");
        Results.protocol(rows.size() <= 5);
        List<PaymentMethod> methods = rows.stream().map(row -> paymentMethod(Json.object(row), null)).toList();
        Set<String> ids = new LinkedHashSet<>();
        long primary = 0;
        for (PaymentMethod method : methods) {
            Results.protocol(ids.add(method.id()));
            if (method.role().equals("PRIMARY")) primary++;
        }
        // Two primaries would leave a caller guessing which instrument a later charge uses.
        Results.protocol(primary <= 1);
        return new PaymentMethodList(methods);
    }
    /**
     * The computed advertising-label state. The server omits {@code missing} when nothing is
     * missing: an element name this client does not know is a protocol failure, because a caller shown an unnamed requirement cannot
     * satisfy it, and the state is never derived from the body.
     */
    static AdvertisingCompliance advertisingCompliance(Object value) {
        Map<String,Object> m = Json.object(value);
        Results.protocol(m.keySet().containsAll(COMPLIANCE_REQUIRED)
            && m.get("required") instanceof Boolean && m.get("complete") instanceof Boolean
            && m.get("enforced") instanceof Boolean);
        boolean required = (Boolean)m.get("required"), complete = (Boolean)m.get("complete");
        boolean enforced = (Boolean)m.get("enforced");
        AdvertisingStage stage;
        try {
            stage = AdvertisingStage.valueOf(Json.string(m,"stage"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        // The stage is the enforced flag spelled out; a pair that disagreed would leave the
        // caller choosing which half to believe.
        Results.protocol(enforced == (stage == AdvertisingStage.ENFORCE));
        List<AdvertisingElement> missing = new ArrayList<>();
        if (m.get("missing") != null) {
            Results.protocol(m.get("missing") instanceof List<?>);
            for (Object row : (List<?>)m.get("missing")) {
                Results.protocol(row instanceof String);
                AdvertisingElement element;
                try {
                    element = AdvertisingElement.valueOf((String)row);
                } catch (IllegalArgumentException e) {
                    throw MsgmcpException.protocol();
                }
                Results.protocol(!missing.contains(element));
                missing.add(element);
            }
        }
        // Completeness is exactly "nothing is missing", and nothing is required of a send that
        // is not advertising in the first place.
        Results.protocol(complete == missing.isEmpty() && (required || missing.isEmpty()));
        return new AdvertisingCompliance(required, complete, missing, enforced, stage);
    }
    /**
     * The member restriction disclosure. Every field is always emitted, and the flag, the scope and the code are one answer stated three times: a row where they
     * disagreed would leave the caller choosing which one describes its next send.
     */
    static SendRestriction sendRestriction(Map<String,Object> m) {
        Results.protocol(m.get("restricted") instanceof Boolean
            && m.get("release_pending") instanceof Boolean);
        boolean restricted = (Boolean)m.get("restricted");
        String scope = Json.string(m,"scope"), code = Json.string(m,"code");
        String counted = Json.string(m,"counted_type");
        long count = Json.number(m,"report_count"), threshold = Json.number(m,"threshold_at");
        long operators = Json.number(m,"release_operators");
        Results.protocol(SCOPES.contains(scope) && CODES.contains(code)
            && COUNTED_TYPES.contains(counted) && count >= 0 && operators >= 2
            && restricted == !scope.isEmpty() && code.isEmpty() == scope.isEmpty()
            && scope.equals("ADVERTISING") == code.equals("report_restricted_advertising"));
        // A restriction is a crossed rung: it names the rung, and the count reached it.
        Results.protocol(restricted ? threshold >= 1 && count >= threshold : threshold == 0);
        return new SendRestriction(restricted,
            scope.isEmpty() ? RestrictionScope.NONE : RestrictionScope.valueOf(scope),
            code, counted, count, threshold, (int)operators, (Boolean)m.get("release_pending"));
    }
    static SupportHistoryEntry historyEntry(Object value) {
        Map<String,Object> m = Json.object(value);
        String id = Json.string(m,"id"), body = Json.string(m,"body");
        String status = Json.string(m,"status"), retention = Json.string(m,"retention");
        long version = Json.number(m,"version");
        Results.protocol(identifier(id) && !body.isEmpty() && body.codePointCount(0, body.length()) <= 10000
            && SUPPORT_STATES.contains(status) && version > 0
            && (retention.equals("ARCHIVED") || retention.equals("ANSWERED"))
            && m.get("replies") instanceof List<?>);
        List<SupportReply> replies = ((List<?>)m.get("replies")).stream()
            .map(MemberSupportResults::reply).toList();
        Instant replied = m.containsKey("replied_at") ? Results.instant(Json.string(m,"replied_at")) : null;
        return new SupportHistoryEntry(id, body, status, version, replies,
            Results.instant(Json.string(m,"created_at")), Results.instant(Json.string(m,"updated_at")),
            replied, retention, Json.number(m,"file_count"), MemberSupportResults.files(m));
    }
    static SupportHistoryPage history(Map<String,Object> m, SupportHistoryQuery query) {
        Results.protocol(m.get("items") instanceof List<?>);
        List<?> rows = (List<?>)m.get("items");
        int limit = query == null || query.limit() == null ? 30 : query.limit();
        Results.protocol(rows.size() <= limit);
        String cursor = null;
        if (m.containsKey("next_cursor")) {
            cursor = Json.string(m,"next_cursor");
            Results.protocol(cursor.matches("[a-zA-Z0-9_-]{1,2048}"));
        }
        return new SupportHistoryPage(rows.stream().map(MemberResults::historyEntry).toList(), cursor);
    }
}
