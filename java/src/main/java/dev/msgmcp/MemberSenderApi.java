package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberSenderModels.*;

/**
 * Member sender surface: registration review (SR54), evidence metadata (SE52) and the
 * member-owned sender preferences (SND01/SND02). Operator review routes are not exposed, and
 * the evidence bytes themselves are never carried by this client.
 */
public final class MemberSenderApi {
    private static final String DISPLAY_NAME =
        "[^\\u0000-\\u001F\\u007F-\\u009F\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]*";
    private final MemberRoutes routes;
    MemberSenderApi(MemberRoutes routes) { this.routes = routes; }

    private static void version(long value) {
        MsgmcpException.require(value >= 1 && value <= 9007199254740991L);
    }
    private static String identifier(String value, int max) {
        MsgmcpException.require(value != null && !value.isEmpty() && value.length() <= max);
        Inputs.visible(value, max);
        return value;
    }
    /** Replacement and submission documents carry a declared kind and an evidence id only. */
    private static List<Object> documents(List<SenderDocumentReference> references) {
        MsgmcpException.require(references != null);
        List<Object> out = new java.util.ArrayList<>();
        for (SenderDocumentReference reference : references) {
            MsgmcpException.require(reference != null
                && MemberSenderResults.DOCUMENT_KINDS.contains(reference.kind()));
            Map<String,Object> item = new LinkedHashMap<>();
            item.put("kind", reference.kind());
            item.put("evidence_id", identifier(reference.evidenceId(), 128));
            out.add(item);
        }
        return out;
    }

    /** SR54-M01: the member view of one sender registration, rejection included when present. */
    public SenderRegistration senderRegistration(String senderId) {
        identifier(senderId, 128);
        String url = routes.v1("/senders/" + Inputs.segment(senderId) + "/registration");
        return MemberSenderResults.senderRegistration(routes.read(url), routes.workspace(), senderId);
    }

    /** SR54-M02: re-submits the documents a rejection asked for, under the caller's own key. */
    public SenderRegistrationSnapshot appealSender(String senderId, SenderAppealInput input, String idempotencyKey) {
        identifier(senderId, 128);
        MsgmcpException.require(input != null);
        Inputs.visible(idempotencyKey, 128);
        version(input.expectedRegistrationVersion());
        version(input.expectedPolicyVersion());
        version(input.noticeVersion());
        version(input.retentionVersion());
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_registration_version", input.expectedRegistrationVersion());
        body.put("expected_policy_version", input.expectedPolicyVersion());
        body.put("rejection_id", identifier(input.rejectionId(), 128));
        body.put("notice_version", input.noticeVersion());
        body.put("retention_version", input.retentionVersion());
        body.put("replacements", documents(input.replacements()));
        if (input.duplicatedNumberReason() != null) {
            Inputs.bytes(input.duplicatedNumberReason(), 200, true);
            body.put("duplicated_number_reason", input.duplicatedNumberReason());
        }
        String url = routes.v1("/senders/" + Inputs.segment(senderId) + "/appeal");
        return MemberSenderResults.senderSnapshot(
            routes.mutate(url, "POST", Json.write(body), idempotencyKey, 200),
            routes.workspace(), senderId);
    }

    /** SR54-M03: submits a company registration; the route declares 201 for both first and replay. */
    public SenderCompanyRegistrationSnapshot createCompanyRegistration(
            SenderCompanyRegistrationInput input, String idempotencyKey) {
        MsgmcpException.require(input != null);
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(input.applicantRole() != null
            && (input.applicantRole().equals("EMPLOYER") || input.applicantRole().equals("EMPLOYEE"))
            && input.registrationNumber() != null && input.registrationNumber().matches("[0-9]{10}")
            && input.invoiceEmail() != null && input.invoiceEmail().length() <= 254
            && input.invoiceEmail().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"));
        version(input.noticeVersion());
        version(input.retentionVersion());
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("applicant_role", input.applicantRole());
        body.put("registration_number", input.registrationNumber());
        body.put("invoice_email", input.invoiceEmail());
        body.put("identity_evidence", identifier(input.identityEvidence(), 512));
        body.put("business_status_evidence", identifier(input.businessStatusEvidence(), 512));
        body.put("documents", documents(input.documents()));
        body.put("notice_version", input.noticeVersion());
        body.put("retention_version", input.retentionVersion());
        return MemberSenderResults.companySnapshot(
            routes.mutate(routes.v1("/company-registrations"), "POST", Json.write(body), idempotencyKey, 201),
            routes.workspace(), null);
    }

    /** SR54-M04: the member view of one company registration. */
    public SenderCompanyRegistration companyRegistration(String companyRegistrationId) {
        identifier(companyRegistrationId, 128);
        String url = routes.v1("/company-registrations/" + Inputs.segment(companyRegistrationId));
        return MemberSenderResults.companyRegistration(routes.read(url), routes.workspace(), companyRegistrationId);
    }

    /** SR54-M05: appeals a rejected company registration under the caller's expected version. */
    public SenderCompanyRegistrationSnapshot appealCompanyRegistration(String companyRegistrationId,
            SenderCompanyAppealInput input, String idempotencyKey) {
        identifier(companyRegistrationId, 128);
        MsgmcpException.require(input != null);
        Inputs.visible(idempotencyKey, 128);
        version(input.expectedVersion());
        version(input.noticeVersion());
        version(input.retentionVersion());
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("expected_version", input.expectedVersion());
        body.put("rejection_id", identifier(input.rejectionId(), 128));
        body.put("notice_version", input.noticeVersion());
        body.put("retention_version", input.retentionVersion());
        body.put("replacements", documents(input.replacements()));
        String url = routes.v1("/company-registrations/" + Inputs.segment(companyRegistrationId) + "/appeal");
        return MemberSenderResults.companySnapshot(
            routes.mutate(url, "POST", Json.write(body), idempotencyKey, 200),
            routes.workspace(), companyRegistrationId);
    }

    /** SR54-M06: the route forbids Idempotency-Key, so none is accepted or sent. */
    public SenderCompanyBusinessStatus observeCompanyBusinessStatus(String registrationNumber) {
        MsgmcpException.require(registrationNumber != null && registrationNumber.matches("[0-9]{10}"));
        String body = Json.write(Map.of("registration_number", registrationNumber));
        return MemberSenderResults.businessStatus(routes.mutate(
            routes.v1("/company-business-status-observations"), "POST", body, null, 201));
    }

    /** SE52-M01: the evidence notice, retention policy and accepted document kinds. */
    public SenderEvidencePolicy senderEvidencePolicy() {
        return MemberSenderResults.evidencePolicy(routes.read(routes.v1("/sender-evidence/policy")));
    }

    /** SE52-M03: metadata for one stored document; the bytes are never published to a member. */
    public SenderEvidenceDocument senderEvidence(String evidenceId) {
        identifier(evidenceId, 128);
        String url = routes.v1("/sender-evidence/" + Inputs.segment(evidenceId));
        return MemberSenderResults.evidence(routes.read(url), evidenceId);
    }

    /** SE52-M04: a CAS delete that declares 200 and answers with the final metadata. */
    public SenderEvidenceDocument deleteSenderEvidence(String evidenceId, long expectedVersion) {
        identifier(evidenceId, 128);
        version(expectedVersion);
        String body = Json.write(Map.of("expected_version", expectedVersion));
        String url = routes.v1("/sender-evidence/" + Inputs.segment(evidenceId));
        return MemberSenderResults.evidence(routes.mutate(url, "DELETE", body, null, 200), evidenceId);
    }

    /** SND01: member-owned display metadata; the route forbids Idempotency-Key. */
    public SenderMetadata setSenderDisplayName(String senderId, String displayName, long expectedVersion) {
        identifier(senderId, 128);
        MsgmcpException.require(displayName != null && displayName.length() <= 128
            && displayName.matches(DISPLAY_NAME));
        Inputs.bytes(displayName, 512, false);
        version(expectedVersion);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("display_name", displayName);
        body.put("expected_version", expectedVersion);
        String url = routes.v1("/senders/" + Inputs.segment(senderId) + "/display-name");
        return MemberSenderResults.metadata(
            routes.mutate(url, "POST", Json.write(body), null, 200), senderId);
    }

    /** SND02: promotes one sender to the workspace default; the route forbids Idempotency-Key. */
    public SenderDefault setDefaultSender(String senderId, long expectedVersion) {
        MsgmcpException.require(senderId != null && MemberResults.identifier(senderId));
        version(expectedVersion);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("sender_id", senderId);
        body.put("expected_version", expectedVersion);
        return MemberSenderResults.senderDefault(
            routes.mutate(routes.v1("/sender-default"), "POST", Json.write(body), null, 200), senderId);
    }

    /**
     * M24: submits one sender for registration. The route declares 201 and no Idempotency-Key,
     * so none is accepted or sent and the answer is the sender's own first snapshot.
     */
    public Models.Sender createSender(Models.SenderCreateInput input) {
        MsgmcpException.require(input != null && Inputs.e164(input.canonicalSender()));
        String body = Json.write(Map.of("canonical_sender", input.canonicalSender()));
        return Results.createdSender(routes.mutate(routes.v1("/senders"), "POST", body, null, 201), input);
    }

    /** M25: one bounded page of the workspace's own senders, ordered by the opaque cursor. */
    public SenderPage listSenders(Models.SenderQuery query) {
        String url = routes.v1("/senders") + Inputs.query(Inputs.senderPage(query));
        return MemberSenderResults.senders(routes.read(url), query);
    }

    /** M26: one sender of the workspace. */
    public Models.Sender sender(String senderId) {
        return Results.sender(routes.read(routes.v1("/senders/" + Inputs.segment(senderId))), senderId);
    }

    /** M27: the policy history of one sender. */
    public Models.SenderHistoryPage senderHistory(String senderId, Models.SenderQuery query) {
        String url = routes.v1("/senders/" + Inputs.segment(senderId) + "/history")
            + Inputs.query(Inputs.senderPage(query));
        return Results.senderHistory(routes.read(url), query);
    }

    /** SND03: retires one sender at the caller's expected version; the route declares no key. */
    public SenderLifecycle retireSender(String senderId, long expectedVersion) {
        return lifecycle(senderId, "/delete", expectedVersion, "retired");
    }

    /** SND04: re-registers one retired sender at the caller's expected version. */
    public SenderLifecycle reRegisterSender(String senderId, long expectedVersion) {
        return lifecycle(senderId, "/re-register", expectedVersion, "active");
    }

    private SenderLifecycle lifecycle(String senderId, String suffix, long expectedVersion, String declared) {
        String url = routes.v1("/senders/" + Inputs.segment(senderId) + suffix);
        return MemberSenderResults.lifecycle(routes.mutate(url, "POST",
            MemberResults.expectedVersionBody(expectedVersion), null, 200), senderId, declared);
    }
}
