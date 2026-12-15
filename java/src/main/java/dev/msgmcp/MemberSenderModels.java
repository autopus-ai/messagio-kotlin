package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public value types for the member sender-review, sender-evidence and sender-preference
 * routes. Every projection is closed: only the fields the member projection declares appear
 * here, so an operator-only review field or a provider payload has nowhere to land.
 */
public final class MemberSenderModels {
    private MemberSenderModels() {}

    /** One evidence document attached to a submission or an appeal. */
    public record SenderDocumentReference(String kind, String evidenceId) {}

    /** Body of SR54-M02: the registration and policy versions the caller believes current. */
    public record SenderAppealInput(long expectedRegistrationVersion, long expectedPolicyVersion,
        String rejectionId, long noticeVersion, long retentionVersion,
        List<SenderDocumentReference> replacements, String duplicatedNumberReason) {}

    /** Body of SR54-M03. */
    public record SenderCompanyRegistrationInput(String applicantRole, String registrationNumber,
        String invoiceEmail, String identityEvidence, String businessStatusEvidence,
        List<SenderDocumentReference> documents, long noticeVersion, long retentionVersion) {}

    /** Body of SR54-M05. */
    public record SenderCompanyAppealInput(long expectedVersion, String rejectionId,
        long noticeVersion, long retentionVersion, List<SenderDocumentReference> replacements) {}

    /** The member-visible rejection of a sender registration. */
    public record SenderRejection(String rejectionId, String disposition, String reasonCode,
        String message, List<String> requiredCorrections) {}

    /** SR54-M01: the full member view of one sender registration. */
    public record SenderRegistration(String workspaceId, String senderId, String branch,
        String numberType, String contractorType, String delegationRole,
        String companyRegistrationId, Long companyAuthorityFence, boolean duplicate,
        String canonicalSenderMask, String registrationStatus, long registrationVersion,
        String reviewState, long policyVersion, long noticeVersion, long retentionVersion,
        SenderRejection rejection) {}

    /** The snapshot a sender appeal answers with. */
    public record SenderRegistrationSnapshot(String workspaceId, String senderId, String branch,
        String numberType, String contractorType, String delegationRole,
        String companyRegistrationId, Long companyAuthorityFence, boolean duplicate,
        String canonicalSenderMask, String registrationStatus, long registrationVersion,
        String reviewState, long policyVersion, long noticeVersion, long retentionVersion) {}

    /** The member-visible rejection of a company registration. */
    public record SenderCompanyRejection(String rejectionId, String disposition, String reasonCode,
        String message, List<String> requiredKinds) {}

    /** SR54-M04: the full member view of one company registration. */
    public record SenderCompanyRegistration(String workspaceId, String companyRegistrationId,
        String applicantRole, String status, long version, long authorityFence,
        String registrationNumberMask, long noticeVersion, long retentionVersion,
        SenderCompanyRejection rejection) {}

    /** The snapshot a company submission or appeal answers with. */
    public record SenderCompanyRegistrationSnapshot(String workspaceId, String companyRegistrationId,
        String applicantRole, String status, long version, long authorityFence,
        String registrationNumberMask, long noticeVersion, long retentionVersion) {}

    /** SR54-M06: a verified business status plus its one-use bearer. */
    public record SenderCompanyBusinessStatus(String status, String evidence) {}

    /** The upload bounds the evidence policy publishes. */
    public record SenderEvidenceFileRules(long maxBytes, List<String> allowedMimes, boolean noFilename) {}

    /** SE52-M01: the notice, the retention policy and the accepted document kinds. */
    public record SenderEvidencePolicy(String noticeId, long noticeVersion, String locale,
        String noticeText, Instant effectiveAt, String retentionPolicyId, long retentionVersion,
        List<String> companyDocumentKinds, List<String> senderDocumentKinds,
        SenderEvidenceFileRules fileRules) {}

    /** SE52-M03 and SE52-M04: evidence metadata only; the bytes are never published. */
    public record SenderEvidenceDocument(String evidenceId, String purpose, String kind,
        String status, String mime, long byteCount, long version, long noticeVersion,
        long retentionVersion, Instant unboundExpiresAt) {}

    /** SND01: the sender's member-owned display metadata. */
    public record SenderMetadata(String senderId, String displayName, long metadataVersion) {}

    /** SND02: the workspace default sender. */
    public record SenderDefault(String senderId, long version, boolean available) {}

    /** M25: one bounded page of the workspace's own senders. */
    public record SenderPage(List<Models.Sender> senders, String nextCursor) {
        public SenderPage { senders = List.copyOf(senders); }
    }

    /**
     * SND03 and SND04: the answered lifecycle of one sender. The state is reported exactly as
     * the route returned it, so a retirement that answers active is refused, not relabelled.
     */
    public record SenderLifecycle(String senderId, String lifecycle, long lifecycleVersion) {}
}
