package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for the member finance families: wallet alert settings, funding reads, refund
 * reads, proof settings and account notification recipients. Money is carried exactly as the
 * contract declares it: the wallet alert threshold is a decimal string and stays a String, while
 * every KRW amount the funding and refund contracts declare as an integer stays a long.
 */
public final class MemberFinanceModels {
    private MemberFinanceModels() {}

    /** WAS01/WAS02 response: the alert threshold is a contract decimal string, never rescaled. */
    public record WalletAlertSettings(boolean enabled, String thresholdKrw, long version) {}

    /** WAS02 request: the caller states both the threshold and the version it expects to replace. */
    public record WalletAlertSettingsInput(boolean enabled, String thresholdKrw, long expectedVersion) {}

    /** FND03 response. */
    public record FundingOrder(String id, String workspaceId, long amountKrw, String state,
        Instant createdAt, Instant expiresAt) {}

    /** FND01 response: the whole page plus the client key the server echoes. */
    public record FundingOrderPage(List<FundingOrder> orders, String clientKey) {}

    /** A refund allocation against one funding order. */
    public record RefundAllocation(String id, String orderId, int ordinal, long amountKrw, String state) {}

    /** RFD04/RFD05 response; bankMask is absent unless the refund carries one. */
    public record Refund(String id, String workspaceId, String policyId, long policyVersion,
        long grossKrw, long feeKrw, long netKrw, String kind, String state, long version,
        String bankMask, Instant createdAt, Instant updatedAt, List<RefundAllocation> allocations) {}

    /** RFD01 response; nextCursor is null when the server reports no further page. */
    public record RefundPage(List<Refund> requests, String nextCursor) {}

    /** RFD01 query: an omitted bound is simply not sent. */
    public record RefundQuery(Integer limit, String cursor) {}

    /** The proof method a workspace has stored, as projected by PFS01/PFS02. */
    public sealed interface ProofMethod permits ProofNone, ProofTaxInvoice, ProofCashReceipt {}

    /** The proof method a caller asks PFS02 to store. */
    public sealed interface ProofChoice permits ProofNone, ProofTaxInvoiceInput, ProofCashReceiptInput {}

    /** No proof document is issued. Valid both as a stored method and as a requested one. */
    public record ProofNone() implements ProofMethod, ProofChoice {}

    /** A stored tax invoice configuration; addressDetail is absent unless stored. */
    public record ProofTaxInvoice(String type, String businessNumber, List<String> emails,
        String companyName, String representativeName, String businessType, String businessItem,
        String address, String addressDetail) implements ProofMethod {}

    /** A stored cash receipt configuration: the identity is only ever read back masked. */
    public record ProofCashReceipt(String type, String name, String identityMask) implements ProofMethod {}

    /** A requested tax invoice configuration. */
    public record ProofTaxInvoiceInput(String type, String businessNumber, List<String> emails,
        String companyName, String representativeName, String businessType, String businessItem,
        String address, String addressDetail) implements ProofChoice {}

    /** A requested cash receipt configuration; an omitted identity keeps the stored one. */
    public record ProofCashReceiptInput(String type, String name, String identityNumber) implements ProofChoice {}

    /** PFS01/PFS02 response; updatedAt is absent until the document has been written. */
    public record ProofSettings(String workspaceId, long version, ProofMethod settings,
        String verificationState, Instant updatedAt) {}

    /** PFS02 request. */
    public record ProofSettingsInput(long expectedVersion, ProofChoice settings) {}

    /** A single account notification recipient; email is absent when none is stored. */
    public record NotificationRecipient(String recipientId, String name, String phone, String email,
        List<String> channels, boolean notifyEnabled, long version) {}

    /** RCP01 response. */
    public record NotificationRecipientList(List<NotificationRecipient> recipients) {}

    /** RCP02 request: an omitted channel set or notify flag is not sent. */
    public record NotificationRecipientInput(String name, String phone, String email,
        List<String> channels, Boolean notifyEnabled) {}

    /**
     * RCP03 request. The contract allows email to be cleared by an explicit null, so clearing is
     * a distinct instruction rather than an omitted field, and at least one field beside the
     * expected version must be stated.
     */
    public record NotificationRecipientPatch(long expectedVersion, String name, String phone,
        String email, boolean clearEmail, List<String> channels, Boolean notifyEnabled) {}
}
