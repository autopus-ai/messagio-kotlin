package dev.msgmcp;

import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberSenderModels.*;

/**
 * Projections for the member sender families. Any field the member projection does not
 * declare - an operator reason, a reviewer note, a provider payload - is dropped: the typed
 * results have nowhere to hold it, so a widened server response never leaks through the SDK.
 */
final class MemberSenderResults {
    private MemberSenderResults() {}

    static final Set<String> DOCUMENT_KINDS = Set.of("COMPANY_BUSINESS_LICENSE_DOC",
        "COMPANY_EMPLOYEE_VERIFICATION_DOC", "SENDER_TELECOM_VERIFICATION_DOC",
        "SENDER_COMPANY_EMPLOYEE_VERIFICATION_DOC", "SENDER_NUMBER_PREREGISTRATION_DOC",
        "SENDER_DELEGATEE_PERSON_IDENTITY_DOC", "SENDER_DELEGATEE_EMPLOYEE_VERIFICATION_DOC",
        "SENDER_DELEGATOR_BUSINESS_LICENSE_DOC", "SENDER_DELEGATOR_PERSON_IDENTITY_DOC",
        "SENDER_DELEGATOR_EMPLOYEE_VERIFICATION_DOC");
    private static final Set<String> COMPANY_KINDS = Set.of("COMPANY_BUSINESS_LICENSE_DOC",
        "COMPANY_EMPLOYEE_VERIFICATION_DOC");
    private static final Set<String> SENDER_KINDS = Set.of("SENDER_TELECOM_VERIFICATION_DOC",
        "SENDER_COMPANY_EMPLOYEE_VERIFICATION_DOC", "SENDER_NUMBER_PREREGISTRATION_DOC",
        "SENDER_DELEGATEE_PERSON_IDENTITY_DOC", "SENDER_DELEGATEE_EMPLOYEE_VERIFICATION_DOC",
        "SENDER_DELEGATOR_BUSINESS_LICENSE_DOC", "SENDER_DELEGATOR_PERSON_IDENTITY_DOC",
        "SENDER_DELEGATOR_EMPLOYEE_VERIFICATION_DOC");
    private static final Set<String> REASON_CODES = Set.of("identity_unverified", "ars_unverified",
        "document_missing", "document_stale", "document_unreadable", "information_mismatch",
        "privacy_redaction_required", "ownership_unverified", "duplicate_risk", "policy_risk");
    private static final Set<String> DISPOSITIONS = Set.of("REUPLOAD", "RESTART");
    private static final Set<String> COMPANY_STATES = Set.of("DRAFT", "SUBMITTED", "IN_REVIEW",
        "APPROVED", "REJECTED");
    private static final Set<String> APPLICANT_ROLES = Set.of("EMPLOYER", "EMPLOYEE");
    private static final Set<String> BRANCHES = Set.of("PERSONAL", "BUSINESS", "ELECTION");
    private static final Set<String> NUMBER_TYPES = Set.of("MOBILE", "LANDLINE");
    private static final Set<String> REGISTRATION_STATES = Set.of("pending", "approved", "rejected");
    private static final Set<String> REVIEW_STATES = Set.of("pending", "in_review", "approved", "rejected");
    private static final Set<String> MIMES = Set.of("image/jpeg", "image/png", "application/pdf");
    private static final Set<String> SENDER_FIELDS = Set.of("workspace_id", "sender_id", "branch",
        "number_type", "contractor_type", "delegation_role", "company_registration_id",
        "company_authority_fence", "duplicate", "canonical_sender_mask", "registration_status",
        "registration_version", "review_state", "policy_version", "notice_version",
        "retention_version", "rejection");
    private static final Set<String> SENDER_REQUIRED = Set.of("workspace_id", "sender_id", "branch",
        "number_type", "duplicate", "canonical_sender_mask", "registration_status",
        "registration_version", "review_state", "policy_version", "notice_version", "retention_version");
    private static final Set<String> COMPANY_FIELDS = Set.of("workspace_id", "company_registration_id",
        "applicant_role", "status", "version", "authority_fence", "registration_number_mask",
        "notice_version", "retention_version", "rejection");
    private static final Set<String> COMPANY_REQUIRED = Set.of("workspace_id",
        "company_registration_id", "applicant_role", "status", "version", "authority_fence",
        "registration_number_mask", "notice_version", "retention_version");

    /** Every required member is present; an undeclared member is ignored. */
    private static void closed(Map<String,Object> m, Set<String> known, Set<String> required) {
        Results.protocol(m.keySet().containsAll(required));
    }
    private static String text(Map<String,Object> m, String key) {
        String value = Json.string(m, key);
        Results.protocol(!value.isEmpty() && value.length() <= 4096);
        return value;
    }
    private static String optional(Map<String,Object> m, String key) {
        return m.containsKey(key) ? text(m, key) : null;
    }
    private static long version(Map<String,Object> m, String key) {
        long value = Json.number(m, key);
        Results.protocol(value >= 1);
        return value;
    }
    private static boolean flag(Map<String,Object> m, String key) {
        Results.protocol(m.get(key) instanceof Boolean);
        return (Boolean) m.get(key);
    }
    private static List<String> enums(Object value, Set<String> allowed) {
        Results.protocol(value instanceof List<?>);
        List<String> out = new java.util.ArrayList<>();
        for (Object item : (List<?>) value) {
            Results.protocol(item instanceof String s && allowed.contains(s));
            out.add((String) item);
        }
        return List.copyOf(out);
    }
    private static List<String> corrections(Object value) {
        Results.protocol(value instanceof List<?>);
        List<String> out = new java.util.ArrayList<>();
        for (Object item : (List<?>) value) {
            Results.protocol(item instanceof String s && !s.isEmpty() && s.length() <= 200);
            out.add((String) item);
        }
        return List.copyOf(out);
    }

    private static SenderRejection senderRejection(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("rejection_id", "disposition", "reason_code", "message", "required_corrections"),
            Set.of("rejection_id", "disposition", "reason_code", "message", "required_corrections"));
        String disposition = Json.string(m, "disposition"), reason = Json.string(m, "reason_code");
        Results.protocol(DISPOSITIONS.contains(disposition) && REASON_CODES.contains(reason));
        return new SenderRejection(text(m, "rejection_id"), disposition, reason,
            text(m, "message"), corrections(m.get("required_corrections")));
    }
    private static SenderCompanyRejection companyRejection(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("rejection_id", "disposition", "reason_code", "message", "required_kinds"),
            Set.of("rejection_id", "disposition", "reason_code", "message", "required_kinds"));
        String disposition = Json.string(m, "disposition"), reason = Json.string(m, "reason_code");
        Results.protocol(DISPOSITIONS.contains(disposition) && REASON_CODES.contains(reason));
        return new SenderCompanyRejection(text(m, "rejection_id"), disposition, reason,
            text(m, "message"), enums(m.get("required_kinds"), DOCUMENT_KINDS));
    }

    private static void senderCommon(Map<String,Object> m, String workspace, String senderId) {
        Results.protocol(Json.string(m, "workspace_id").equals(workspace)
            && Json.string(m, "sender_id").equals(senderId)
            && BRANCHES.contains(Json.string(m, "branch"))
            && NUMBER_TYPES.contains(Json.string(m, "number_type"))
            && REGISTRATION_STATES.contains(Json.string(m, "registration_status"))
            && REVIEW_STATES.contains(Json.string(m, "review_state")));
    }
    static SenderRegistration senderRegistration(Map<String,Object> m, String workspace, String senderId) {
        closed(m, SENDER_FIELDS, SENDER_REQUIRED);
        senderCommon(m, workspace, senderId);
        Long fence = m.containsKey("company_authority_fence") ? version(m, "company_authority_fence") : null;
        return new SenderRegistration(workspace, senderId, Json.string(m, "branch"),
            Json.string(m, "number_type"), optional(m, "contractor_type"), optional(m, "delegation_role"),
            optional(m, "company_registration_id"), fence, flag(m, "duplicate"),
            text(m, "canonical_sender_mask"), Json.string(m, "registration_status"),
            version(m, "registration_version"), Json.string(m, "review_state"),
            version(m, "policy_version"), version(m, "notice_version"), version(m, "retention_version"),
            m.containsKey("rejection") ? senderRejection(m.get("rejection")) : null);
    }
    static SenderRegistrationSnapshot senderSnapshot(Map<String,Object> m, String workspace, String senderId) {
        Set<String> known = new java.util.LinkedHashSet<>(SENDER_FIELDS);
        known.remove("rejection");
        closed(m, known, SENDER_REQUIRED);
        senderCommon(m, workspace, senderId);
        Long fence = m.containsKey("company_authority_fence") ? version(m, "company_authority_fence") : null;
        return new SenderRegistrationSnapshot(workspace, senderId, Json.string(m, "branch"),
            Json.string(m, "number_type"), optional(m, "contractor_type"), optional(m, "delegation_role"),
            optional(m, "company_registration_id"), fence, flag(m, "duplicate"),
            text(m, "canonical_sender_mask"), Json.string(m, "registration_status"),
            version(m, "registration_version"), Json.string(m, "review_state"),
            version(m, "policy_version"), version(m, "notice_version"), version(m, "retention_version"));
    }

    // The registration number is only ever published masked, so an unmasked value is refused.
    private static String mask(Map<String,Object> m) {
        String value = Json.string(m, "registration_number_mask");
        Results.protocol(value.matches("\\*{6}[0-9]{4}"));
        return value;
    }
    private static void companyCommon(Map<String,Object> m, String workspace, String companyId) {
        Results.protocol(Json.string(m, "workspace_id").equals(workspace)
            && (companyId == null || Json.string(m, "company_registration_id").equals(companyId))
            && APPLICANT_ROLES.contains(Json.string(m, "applicant_role"))
            && COMPANY_STATES.contains(Json.string(m, "status")));
    }
    static SenderCompanyRegistration companyRegistration(Map<String,Object> m, String workspace, String companyId) {
        closed(m, COMPANY_FIELDS, COMPANY_REQUIRED);
        companyCommon(m, workspace, companyId);
        return new SenderCompanyRegistration(workspace, text(m, "company_registration_id"),
            Json.string(m, "applicant_role"), Json.string(m, "status"), version(m, "version"),
            version(m, "authority_fence"), mask(m), version(m, "notice_version"),
            version(m, "retention_version"),
            m.containsKey("rejection") ? companyRejection(m.get("rejection")) : null);
    }
    static SenderCompanyRegistrationSnapshot companySnapshot(Map<String,Object> m, String workspace, String companyId) {
        closed(m, COMPANY_REQUIRED, COMPANY_REQUIRED);
        companyCommon(m, workspace, companyId);
        return new SenderCompanyRegistrationSnapshot(workspace, text(m, "company_registration_id"),
            Json.string(m, "applicant_role"), Json.string(m, "status"), version(m, "version"),
            version(m, "authority_fence"), mask(m), version(m, "notice_version"),
            version(m, "retention_version"));
    }
    static SenderCompanyBusinessStatus businessStatus(Map<String,Object> m) {
        closed(m, Set.of("status", "evidence"), Set.of("status", "evidence"));
        Results.protocol(Json.string(m, "status").equals("VERIFIED"));
        return new SenderCompanyBusinessStatus("VERIFIED", text(m, "evidence"));
    }

    private static SenderEvidenceFileRules fileRules(Object value) {
        Map<String,Object> m = Json.object(value);
        closed(m, Set.of("max_bytes", "allowed_mimes", "no_filename"),
            Set.of("max_bytes", "allowed_mimes", "no_filename"));
        long max = Json.number(m, "max_bytes");
        Results.protocol(max == 10485760L && flag(m, "no_filename"));
        return new SenderEvidenceFileRules(max, enums(m.get("allowed_mimes"), MIMES), true);
    }
    static SenderEvidencePolicy evidencePolicy(Map<String,Object> m) {
        Set<String> fields = Set.of("notice_id", "notice_version", "locale", "notice_text",
            "effective_at", "retention_policy_id", "retention_version", "company_document_kinds",
            "sender_document_kinds", "file_rules");
        closed(m, fields, fields);
        return new SenderEvidencePolicy(text(m, "notice_id"), version(m, "notice_version"),
            text(m, "locale"), text(m, "notice_text"), Results.instant(Json.string(m, "effective_at")),
            text(m, "retention_policy_id"), version(m, "retention_version"),
            enums(m.get("company_document_kinds"), COMPANY_KINDS),
            enums(m.get("sender_document_kinds"), SENDER_KINDS), fileRules(m.get("file_rules")));
    }
    static SenderEvidenceDocument evidence(Map<String,Object> m, String evidenceId) {
        Set<String> fields = Set.of("evidence_id", "purpose", "kind", "status", "mime",
            "byte_count", "version", "notice_version", "retention_version", "unbound_expires_at");
        closed(m, fields, fields);
        String purpose = Json.string(m, "purpose"), kind = Json.string(m, "kind");
        String mime = Json.string(m, "mime");
        long bytes = Json.number(m, "byte_count");
        Results.protocol(Json.string(m, "evidence_id").equals(evidenceId)
            && (purpose.equals("COMPANY_REGISTRATION") || purpose.equals("SENDER_REGISTRATION"))
            && DOCUMENT_KINDS.contains(kind) && Json.string(m, "status").equals("READY")
            && MIMES.contains(mime) && bytes >= 1 && bytes <= 10485760L);
        return new SenderEvidenceDocument(evidenceId, purpose, kind, "READY", mime, bytes,
            version(m, "version"), version(m, "notice_version"), version(m, "retention_version"),
            Results.instant(Json.string(m, "unbound_expires_at")));
    }

    static SenderMetadata metadata(Map<String,Object> m, String senderId) {
        closed(m, Set.of("sender_id", "display_name", "metadata_version"),
            Set.of("sender_id", "display_name", "metadata_version"));
        Results.protocol(Json.string(m, "sender_id").equals(senderId)
            && Json.string(m, "display_name").length() <= 128);
        return new SenderMetadata(senderId, Json.string(m, "display_name"), version(m, "metadata_version"));
    }
    static SenderDefault senderDefault(Map<String,Object> m, String senderId) {
        closed(m, Set.of("sender_id", "version", "available"), Set.of("sender_id", "version", "available"));
        Results.protocol(Json.string(m, "sender_id").equals(senderId));
        return new SenderDefault(senderId, version(m, "version"), flag(m, "available"));
    }

    /** M25: the senders page. Each row is the same closed sender projection the reads declare. */
    static SenderPage senders(Map<String,Object> m, Models.SenderQuery query) {
        Results.protocol(m.get("senders") instanceof List<?>);
        List<?> rows = (List<?>) m.get("senders");
        int limit = query == null || query.limit() == null ? 50 : query.limit();
        Results.protocol(rows.size() <= limit);
        String cursor = null;
        if (m.containsKey("next_cursor")) {
            cursor = Json.string(m, "next_cursor");
            Results.protocol(cursor.matches("[!-~]{1,256}"));
        }
        List<Models.Sender> senders = new java.util.ArrayList<>(rows.size());
        for (Object row : rows) senders.add(Results.sender(Json.object(row)));
        return new SenderPage(List.copyOf(senders), cursor);
    }

    /**
     * SND03 and SND04: the lifecycle each route declares. A retirement that reports active, or a
     * re-registration that reports retired, is drift and is refused rather than reinterpreted.
     */
    static SenderLifecycle lifecycle(Map<String,Object> m, String senderId, String declared) {
        closed(m, Set.of("sender_id", "lifecycle", "lifecycle_version"),
            Set.of("sender_id", "lifecycle", "lifecycle_version"));
        String state = Json.string(m, "lifecycle");
        Results.protocol(Json.string(m, "sender_id").equals(senderId) && state.equals(declared));
        return new SenderLifecycle(senderId, state, version(m, "lifecycle_version"));
    }
}
