package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import static dev.msgmcp.MemberRcsAuthorityModels.*;

/**
 * Projections for head 80. An undeclared field is ignored; a missing required one, a permission
 * outside the declared four, a repeated permission or a depth that contradicts the parent it
 * names is a protocol failure rather than a value reinterpreted here.
 *
 * The webhook projection names five members and no sixth, so a secret a body carried back is
 * dropped and never reaches the caller.
 */
final class MemberRcsAuthorityResults {
    private MemberRcsAuthorityResults() {}
    private static final Set<String> CONTRACT_FIELDS = Set.of("agency_id", "corp_reg_num",
        "contract_ref", "confirmed_at");
    private static final Set<String> WEBHOOK_FIELDS = Set.of("agency_id", "corp_reg_num",
        "endpoint", "updated_at", "updated_by");
    private static final Set<String> GRANT_REQUIRED = Set.of("id", "brand_id", "agency_id",
        "corp_reg_num", "granter_account_id", "grantee_account_id", "depth", "permissions",
        "granted_at", "expires_at");
    private static final Set<String> GRANT_FIELDS = Set.of("id", "brand_id", "agency_id",
        "corp_reg_num", "granter_account_id", "grantee_account_id", "depth", "permissions",
        "granted_at", "expires_at", "parent_id", "revoked_at", "revoked_by");

    private static void fields(Map<String,Object> m, Set<String> required, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(required));
    }

    private static String text(Map<String,Object> m, String key, int maximum) {
        String value = Json.string(m, key);
        Results.protocol(!value.isEmpty() && value.length() <= maximum);
        return value;
    }

    private static String corporation(Map<String,Object> m) {
        String value = Json.string(m, "corp_reg_num");
        Results.protocol(value.matches("[0-9]{10}"));
        return value;
    }

    static RcsAgencyContract contract(Map<String,Object> m, String agency, String corp) {
        fields(m, CONTRACT_FIELDS, CONTRACT_FIELDS);
        // A contract about another agency or corporation is not the one this read asked for.
        Results.protocol(agency.equals(Json.string(m, "agency_id")));
        Results.protocol(corp.equals(corporation(m)));
        String reference = Json.string(m, "contract_ref");
        Results.protocol(reference.matches("[A-Za-z0-9_:.\\-]{8,128}"));
        return new RcsAgencyContract(agency, corp, reference,
            Results.timestamp(Json.string(m, "confirmed_at")));
    }

    static RcsAgencyWebhook webhook(Map<String,Object> m, String agency, String corp) {
        fields(m, WEBHOOK_FIELDS, WEBHOOK_FIELDS);
        Results.protocol(agency.equals(Json.string(m, "agency_id")));
        Results.protocol(corp.equals(corporation(m)));
        String endpoint = Json.string(m, "endpoint");
        Results.protocol(endpoint.startsWith("https://") && endpoint.length() <= 2048);
        return new RcsAgencyWebhook(agency, corp, endpoint,
            Results.timestamp(Json.string(m, "updated_at")), text(m, "updated_by", 128));
    }

    /** The list answer of RAU03, which is a collection and stays one. */
    static List<RcsAuthorityGrant> grants(Map<String,Object> m, String brand) {
        Results.protocol(m.keySet().containsAll(Set.of("grants")));
        Object rows = m.get("grants");
        Results.protocol(rows instanceof List<?> && ((List<?>) rows).size() <= 512);
        List<RcsAuthorityGrant> out = new ArrayList<>();
        for (Object row : (List<?>) rows) out.add(grant(Json.object(row), brand));
        return List.copyOf(out);
    }

    static RcsAuthorityGrant grant(Map<String,Object> m, String brand) {
        fields(m, GRANT_REQUIRED, GRANT_FIELDS);
        Results.protocol(brand.equals(Json.string(m, "brand_id")));
        long depth = Json.number(m, "depth");
        Results.protocol(depth == 0 || depth == 1);
        Optional<String> parent = m.containsKey("parent_id")
            ? Optional.of(text(m, "parent_id", 128)) : Optional.empty();
        // A delegation is depth one and names its parent; an originated grant is depth zero
        // and has none. Either half alone reads as plausible, so the pair is checked.
        Results.protocol((depth == 1) == parent.isPresent());
        Instant granted = Results.timestamp(Json.string(m, "granted_at"));
        Instant expires = Results.timestamp(Json.string(m, "expires_at"));
        Results.protocol(expires.isAfter(granted));
        Optional<Instant> revoked = m.containsKey("revoked_at")
            ? Optional.of(Results.timestamp(Json.string(m, "revoked_at"))) : Optional.empty();
        Optional<String> revokedBy = m.containsKey("revoked_by")
            ? Optional.of(text(m, "revoked_by", 128)) : Optional.empty();
        String id = Json.string(m, "id");
        Results.protocol(MemberResults.identifier(id));
        return new RcsAuthorityGrant(id, brand, text(m, "agency_id", 64), corporation(m),
            text(m, "granter_account_id", 128), text(m, "grantee_account_id", 128), parent,
            (int) depth, permissions(m, 1), granted, expires, revoked, revokedBy);
    }

    static RcsBrandAuthority effective(Map<String,Object> m, String brand) {
        Results.protocol(m.keySet().containsAll(Set.of("brand_id", "permissions")));
        Results.protocol(brand.equals(Json.string(m, "brand_id")));
        return new RcsBrandAuthority(brand, permissions(m, 0));
    }

    private static List<RcsBrandPermission> permissions(Map<String,Object> m, int minimum) {
        Object rows = m.get("permissions");
        Results.protocol(rows instanceof List<?>);
        List<?> list = (List<?>) rows;
        Results.protocol(list.size() >= minimum && list.size() <= 4);
        Set<RcsBrandPermission> unique = new LinkedHashSet<>();
        for (Object row : list) {
            Results.protocol(row instanceof String);
            Results.protocol(unique.add(RcsBrandPermission.of((String) row)));
        }
        return List.copyOf(unique);
    }
}
