package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberFinanceModels.*;

/**
 * The member finance surface: wallet alert settings, funding order reads, refund reads, proof
 * settings and account notification recipients.
 *
 * The money-moving mutations (funding order creation, confirmation and reconciliation; refund
 * creation, preview, dispatch, withdrawal and reconciliation) are deliberately absent: they move
 * value and require the provider handshake payloads the contract keeps off a member client.
 *
 * Every amount is passed through in the shape the contract declares. The wallet alert threshold
 * is a decimal string on the wire and stays a String; funding and refund KRW amounts are declared
 * integers and stay longs. Nothing is converted, rescaled or rounded.
 */
public final class MemberFinanceApi {
    private final MemberRoutes routes;
    MemberFinanceApi(MemberRoutes routes) { this.routes = routes; }

    private static void version(long value, long minimum) {
        MsgmcpException.require(value >= minimum && value <= 9007199254740991L);
    }
    private static String body(Map<String,Object> value) { return Json.write(value); }

    // --- WAS01/WAS02: wallet alert settings -------------------------------------------------
    /** WAS01. */
    public WalletAlertSettings walletAlertSettings() {
        return MemberFinanceResults.walletAlert(routes.read(routes.v1("/wallet-alert-settings")));
    }
    /** WAS02: replaces the settings at the version the caller expects. */
    public WalletAlertSettings replaceWalletAlertSettings(WalletAlertSettingsInput input, String idempotencyKey) {
        MsgmcpException.require(input != null && input.thresholdKrw() != null
            && input.thresholdKrw().matches(MemberFinanceResults.THRESHOLD));
        version(input.expectedVersion(), 0);
        Inputs.visible(idempotencyKey, 128);
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("enabled", input.enabled());
        payload.put("threshold_krw", input.thresholdKrw());
        payload.put("expected_version", input.expectedVersion());
        return MemberFinanceResults.walletAlert(
            routes.mutate(routes.v1("/wallet-alert-settings"), "PUT", body(payload), idempotencyKey, 200));
    }

    // --- FND01/FND03: funding order reads ---------------------------------------------------
    /** FND01. The route declares no query, so none is sent. */
    public FundingOrderPage listFundingOrders() {
        return MemberFinanceResults.fundingOrders(routes.read(routes.api("/funding/orders")), routes.workspace());
    }
    /** FND03. */
    public FundingOrder getFundingOrder(String orderId) {
        MsgmcpException.require(orderId != null && orderId.matches(MemberFinanceResults.FUNDING_ID));
        FundingOrder order = MemberFinanceResults.fundingOrder(
            routes.read(routes.api("/funding/orders/" + Inputs.segment(orderId))));
        Results.protocol(order.id().equals(orderId) && order.workspaceId().equals(routes.workspace()));
        return order;
    }

    // --- RFD01/RFD04/RFD05: refund reads ----------------------------------------------------
    /** RFD01. An omitted bound is not sent, so the server states its own page size. */
    public RefundPage listRefunds(RefundQuery query) {
        Map<String,String> values = new LinkedHashMap<>();
        if (query != null && query.limit() != null) {
            MsgmcpException.require(query.limit() >= 1 && query.limit() <= 25);
            values.put("limit", String.valueOf(query.limit()));
        }
        if (query != null && query.cursor() != null) {
            MsgmcpException.require(query.cursor().matches(MemberFinanceResults.CURSOR));
            values.put("cursor", query.cursor());
        }
        return MemberFinanceResults.refunds(
            routes.read(routes.api("/refunds" + Inputs.query(values))), routes.workspace());
    }
    /** RFD04. */
    public Refund getRefund(String refundId) {
        MsgmcpException.require(refundId != null && refundId.matches(MemberFinanceResults.REFUND_ID));
        Refund refund = MemberFinanceResults.refund(
            routes.read(routes.api("/refunds/" + Inputs.segment(refundId))));
        Results.protocol(refund.id().equals(refundId) && refund.workspaceId().equals(routes.workspace()));
        return refund;
    }
    /** RFD05: reads back the refund a caller's own earlier idempotency key produced. */
    public Refund refundRequestByIdempotencyKey(String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        Refund refund = MemberFinanceResults.refund(routes.read(
            routes.api("/refunds/by-idempotency/" + Inputs.segment(idempotencyKey) + "/request")));
        Results.protocol(refund.workspaceId().equals(routes.workspace()));
        return refund;
    }

    // --- PFS01/PFS02: proof settings --------------------------------------------------------
    /** PFS01. */
    public ProofSettings proofSettings() {
        return MemberFinanceResults.proofSettings(routes.read(routes.v1("/proof-settings")), routes.workspace());
    }
    /** PFS02: replaces the proof document at the version the caller expects. */
    public ProofSettings replaceProofSettings(ProofSettingsInput input, String idempotencyKey) {
        MsgmcpException.require(input != null && input.settings() != null);
        version(input.expectedVersion(), 0);
        Inputs.visible(idempotencyKey, 128);
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("expected_version", input.expectedVersion());
        payload.put("settings", choice(input.settings()));
        return MemberFinanceResults.proofSettings(
            routes.mutate(routes.v1("/proof-settings"), "PUT", body(payload), idempotencyKey, 200),
            routes.workspace());
    }
    private static Map<String,Object> choice(ProofChoice choice) {
        Map<String,Object> out = new LinkedHashMap<>();
        if (choice instanceof ProofNone) {
            out.put("method", "NONE");
            return out;
        }
        if (choice instanceof ProofCashReceiptInput cash) {
            MsgmcpException.require(cash.type() != null && cash.name() != null);
            Inputs.bytes(cash.name(), 2000, true);
            MsgmcpException.require(!cash.name().isBlank() && cashType(cash.type()));
            out.put("method", "CASH_RECEIPT");
            out.put("type", cash.type());
            out.put("name", cash.name());
            // An omitted identity keeps the stored one; a stated one must be the declared digits.
            if (cash.identityNumber() != null) {
                String digits = cash.identityNumber().replaceAll("[-\\s]", "");
                MsgmcpException.require(digits.matches("[0-9]{10,18}") && cash.identityNumber().length() >= 10);
                out.put("identity_number", cash.identityNumber());
            }
            return out;
        }
        ProofTaxInvoiceInput tax = (ProofTaxInvoiceInput) choice;
        MsgmcpException.require(tax.type() != null && taxType(tax.type())
            && tax.businessNumber() != null && tax.businessNumber().matches("-*([0-9]-*){10}")
            && tax.emails() != null && !tax.emails().isEmpty() && tax.emails().size() <= 2);
        for (String email : tax.emails()) MsgmcpException.require(email != null && !email.isEmpty() && email.length() <= 320);
        out.put("method", "TAX_INVOICE");
        out.put("type", tax.type());
        out.put("business_number", tax.businessNumber());
        out.put("emails", java.util.List.copyOf(tax.emails()));
        out.put("company_name", text(tax.companyName(), true));
        out.put("representative_name", text(tax.representativeName(), false));
        out.put("business_type", text(tax.businessType(), true));
        out.put("business_item", text(tax.businessItem(), true));
        out.put("address", text(tax.address(), true));
        if (tax.addressDetail() != null) out.put("address_detail", text(tax.addressDetail(), false));
        return out;
    }
    private static boolean taxType(String value) {
        return java.util.List.of("CHARGE", "USAGE", "BILLING", "MINUS", "SAVEPLAN", "REFUND_FEE").contains(value);
    }
    private static boolean cashType(String value) {
        return "INCOME_DEDUCTION".equals(value) || "EXPENSE_PROOF".equals(value);
    }
    private static String text(String value, boolean required) {
        Inputs.bytes(value, 2000, required);
        MsgmcpException.require(!required || !value.isBlank());
        return value;
    }

    // --- RCP01..RCP04: account notification recipients --------------------------------------
    /** RCP01. */
    public NotificationRecipientList listNotificationRecipients() {
        return MemberFinanceResults.recipients(routes.read(routes.account("/notification-recipients")));
    }
    /** RCP02: the route declares no idempotency key, so none is sent. */
    public NotificationRecipient createNotificationRecipient(NotificationRecipientInput input) {
        MsgmcpException.require(input != null);
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("name", name(input.name()));
        payload.put("phone", phone(input.phone()));
        if (input.email() != null) payload.put("email", email(input.email()));
        if (input.channels() != null) payload.put("channels", channels(input.channels()));
        if (input.notifyEnabled() != null) payload.put("notify_enabled", input.notifyEnabled());
        return MemberFinanceResults.recipientResult(
            routes.mutate(routes.account("/notification-recipients"), "POST", body(payload), null, 201), null);
    }
    /** RCP03: a partial update at the version the caller expects; an email may be cleared. */
    public NotificationRecipient updateNotificationRecipient(String recipientId, NotificationRecipientPatch patch) {
        MsgmcpException.require(recipientId != null && recipientId.matches(MemberFinanceResults.RECIPIENT_ID));
        MsgmcpException.require(patch != null);
        version(patch.expectedVersion(), 1);
        MsgmcpException.require(!(patch.clearEmail() && patch.email() != null));
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("expected_version", patch.expectedVersion());
        if (patch.name() != null) payload.put("name", name(patch.name()));
        if (patch.phone() != null) payload.put("phone", phone(patch.phone()));
        if (patch.email() != null) payload.put("email", email(patch.email()));
        else if (patch.clearEmail()) payload.put("email", null);
        if (patch.channels() != null) payload.put("channels", channels(patch.channels()));
        if (patch.notifyEnabled() != null) payload.put("notify_enabled", patch.notifyEnabled());
        // The contract requires at least one field beside the expected version.
        MsgmcpException.require(payload.size() >= 2);
        return MemberFinanceResults.recipientResult(routes.mutate(
            routes.account("/notification-recipients/" + Inputs.segment(recipientId)),
            "PATCH", body(payload), null, 200), recipientId);
    }
    /** RCP04: a declared 204 route carrying the caller's expected version. */
    public void deleteNotificationRecipient(String recipientId, long expectedVersion) {
        MsgmcpException.require(recipientId != null && recipientId.matches(MemberFinanceResults.RECIPIENT_ID));
        version(expectedVersion, 1);
        routes.remove(routes.account("/notification-recipients/" + Inputs.segment(recipientId)),
            "DELETE", body(new LinkedHashMap<>(Map.of("expected_version", expectedVersion))), null);
    }
    private static String name(String value) {
        MsgmcpException.require(value != null && !value.isEmpty() && value.length() <= 10);
        Inputs.bytes(value, 64, true);
        return value;
    }
    private static String phone(String value) {
        MsgmcpException.require(value != null && value.length() <= 18
            && value.matches("(\\+82-?|0)(1[016789])-?([0-9]{3,4})-?([0-9]{4})"));
        return value;
    }
    private static String email(String value) {
        MsgmcpException.require(value.length() <= 512 && value.matches(MemberFinanceResults.EMAIL)
            && !value.startsWith(".") && !value.contains("..") && !value.contains(".@"));
        return value;
    }
    private static java.util.List<String> channels(java.util.List<String> values) {
        MsgmcpException.require(!values.isEmpty() && values.size() <= 4);
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String value : values) {
            MsgmcpException.require(MemberFinanceResults.CHANNELS.contains(value) && !out.contains(value));
            out.add(value);
        }
        return java.util.List.copyOf(out);
    }
}
