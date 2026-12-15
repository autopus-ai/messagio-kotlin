package dev.msgmcp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static dev.msgmcp.MemberFinanceModels.*;

/**
 * Projections for the member finance families. A member this client does not declare is ignored and never projected (forward compatibility).
 * A missing required member or an out-of-vocabulary value is a protocol failure rather than a
 * defaulted value. No money value is ever converted,
 * rescaled or rounded here; it is carried through in the shape the contract declares.
 */
final class MemberFinanceResults {
    private MemberFinanceResults() {}
    private static final long MAX = 9007199254740991L;
    private static final List<String> FUNDING_STATES = List.of("PENDING", "UNKNOWN", "SUCCEEDED", "EXPIRED", "FAILED");
    private static final List<String> REFUND_STATES = List.of("RESERVED", "UNKNOWN", "SUCCEEDED", "RELEASED");
    private static final List<String> REFUND_KINDS = List.of("BANK", "CARD", "CANCEL");
    private static final List<String> POLICIES = List.of("balance-refund-v1", "unused-cancel-v1");
    private static final List<String> TAX_TYPES = List.of("CHARGE", "USAGE", "BILLING", "MINUS", "SAVEPLAN", "REFUND_FEE");
    private static final List<String> CASH_TYPES = List.of("INCOME_DEDUCTION", "EXPENSE_PROOF");
    private static final List<String> VERIFICATION = List.of("NOT_REQUIRED", "UNVERIFIED");
    static final List<String> CHANNELS = List.of("ALL", "SMS", "KKO", "RCS");
    static final String THRESHOLD = "[1-9][0-9]{4,15}";
    static final String FUNDING_ID = "fund_[A-Za-z0-9_-]{43}";
    static final String REFUND_ID = "ref_[A-Za-z0-9_-]{43}";
    static final String RECIPIENT_ID = "[A-Za-z0-9][A-Za-z0-9_-]{0,127}";
    static final String CURSOR = "[A-Za-z0-9_-]{1,512}";
    static final String EMAIL = "[A-Za-z0-9._%+\\-]{1,64}@[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
        + "(\\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+";

    private static boolean flag(Map<String,Object> m, String key) {
        Results.protocol(m.get(key) instanceof Boolean);
        return (Boolean) m.get(key);
    }
    private static List<Object> array(Object value, int max) {
        Results.protocol(value instanceof List<?> list && list.size() <= max);
        return List.copyOf((List<?>) value);
    }
    /** Rejects an object missing a required member; an undeclared member is ignored. */
    private static void fields(Map<String,Object> m, Set<String> required, Set<String> optional) {
        Results.protocol(m.keySet().containsAll(required));
    }
    private static String optionalString(Map<String,Object> m, String key, String pattern) {
        if (!m.containsKey(key)) return null;
        String value = Json.string(m, key);
        Results.protocol(value.matches(pattern));
        return value;
    }

    static WalletAlertSettings walletAlert(Map<String,Object> m) {
        fields(m, Set.of("enabled", "threshold_krw", "version"), Set.of());
        String threshold = Json.string(m, "threshold_krw");
        long version = Json.number(m, "version");
        // The threshold is a decimal string on the wire and is reported as one: parsing it into a
        // number here would be a conversion the contract does not declare.
        Results.protocol(threshold.matches(THRESHOLD) && version <= MAX);
        return new WalletAlertSettings(flag(m, "enabled"), threshold, version);
    }

    static FundingOrder fundingOrder(Object value) {
        Map<String,Object> m = Json.object(value);
        fields(m, Set.of("id", "workspace_id", "amount_krw", "state", "created_at", "expires_at"), Set.of());
        String id = Json.string(m, "id"), workspace = Json.string(m, "workspace_id");
        String state = Json.string(m, "state");
        long amount = Json.number(m, "amount_krw");
        Results.protocol(id.matches(FUNDING_ID) && MemberResults.identifier(workspace)
            && FUNDING_STATES.contains(state) && amount >= 1 && amount <= 9999999999L);
        Instant created = Results.instant(Json.string(m, "created_at"));
        Instant expires = Results.instant(Json.string(m, "expires_at"));
        return new FundingOrder(id, workspace, amount, state, created, expires);
    }

    static FundingOrderPage fundingOrders(Map<String,Object> m, String workspace) {
        fields(m, Set.of("orders", "client_key"), Set.of());
        String clientKey = Json.string(m, "client_key");
        Results.protocol(clientKey.matches("[!-~]{1,128}"));
        List<FundingOrder> orders = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : array(m.get("orders"), 100)) {
            FundingOrder order = fundingOrder(item);
            Results.protocol(order.workspaceId().equals(workspace) && seen.add(order.id()));
            orders.add(order);
        }
        return new FundingOrderPage(List.copyOf(orders), clientKey);
    }

    private static RefundAllocation allocation(Object value) {
        Map<String,Object> m = Json.object(value);
        fields(m, Set.of("id", "order_id", "ordinal", "amount_krw", "state"), Set.of());
        String id = Json.string(m, "id"), order = Json.string(m, "order_id"), state = Json.string(m, "state");
        long ordinal = Json.number(m, "ordinal"), amount = Json.number(m, "amount_krw");
        Results.protocol(id.matches("ral_[A-Za-z0-9_-]{43}") && order.matches(FUNDING_ID)
            && ordinal <= 63 && amount >= 1 && amount <= 9999999999L && REFUND_STATES.contains(state));
        return new RefundAllocation(id, order, (int) ordinal, amount, state);
    }

    static Refund refund(Object value) {
        Map<String,Object> m = Json.object(value);
        fields(m, Set.of("policy_id", "policy_version", "gross_krw", "fee_krw", "net_krw", "id",
            "workspace_id", "kind", "state", "version", "created_at", "updated_at", "allocations"),
            Set.of("bank_mask"));
        String id = Json.string(m, "id"), workspace = Json.string(m, "workspace_id");
        String policy = Json.string(m, "policy_id"), kind = Json.string(m, "kind"), state = Json.string(m, "state");
        long policyVersion = Json.number(m, "policy_version"), version = Json.number(m, "version");
        long gross = Json.number(m, "gross_krw"), fee = Json.number(m, "fee_krw"), net = Json.number(m, "net_krw");
        // The three amounts are reported exactly as received; the identity is only a consistency
        // check on the payload, never a recomputation of a reported value.
        Results.protocol(id.matches(REFUND_ID) && workspace.matches("[!-~]{1,128}")
            && POLICIES.contains(policy) && policyVersion == 1 && REFUND_KINDS.contains(kind)
            && REFUND_STATES.contains(state) && version >= 1 && version <= MAX
            && gross >= 1 && gross <= MAX && fee <= MAX && net >= 1 && net <= MAX && gross - fee == net);
        String mask = m.containsKey("bank_mask") ? Json.string(m, "bank_mask") : null;
        Results.protocol(mask == null || (!mask.isEmpty() && mask.length() <= 128));
        List<RefundAllocation> allocations = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : array(m.get("allocations"), 64)) {
            RefundAllocation entry = allocation(item);
            Results.protocol(seen.add(entry.id()));
            allocations.add(entry);
        }
        return new Refund(id, workspace, policy, policyVersion, gross, fee, net, kind, state, version,
            mask, Results.instant(Json.string(m, "created_at")),
            Results.instant(Json.string(m, "updated_at")), List.copyOf(allocations));
    }

    static RefundPage refunds(Map<String,Object> m, String workspace) {
        fields(m, Set.of("requests"), Set.of("next_cursor"));
        List<Refund> requests = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : array(m.get("requests"), 25)) {
            Refund refund = refund(item);
            Results.protocol(refund.workspaceId().equals(workspace) && seen.add(refund.id()));
            requests.add(refund);
        }
        return new RefundPage(List.copyOf(requests), optionalString(m, "next_cursor", CURSOR));
    }

    private static ProofMethod method(Object value) {
        Map<String,Object> m = Json.object(value);
        String method = Json.string(m, "method");
        switch (method) {
            case "NONE" -> {
                return new ProofNone();
            }
            case "CASH_RECEIPT" -> {
                fields(m, Set.of("method", "type", "name", "identity_mask"), Set.of());
                String type = Json.string(m, "type"), name = Json.string(m, "name");
                String mask = Json.string(m, "identity_mask");
                Results.protocol(CASH_TYPES.contains(type) && !name.isBlank() && name.length() <= 2000
                    && mask.matches("\\*{6,14}[0-9]{4}"));
                return new ProofCashReceipt(type, name, mask);
            }
            case "TAX_INVOICE" -> {
                fields(m, Set.of("method", "type", "business_number", "emails", "company_name",
                    "representative_name", "business_type", "business_item", "address"), Set.of("address_detail"));
                String type = Json.string(m, "type"), number = Json.string(m, "business_number");
                List<String> emails = new ArrayList<>();
                for (Object item : array(m.get("emails"), 2)) {
                    Results.protocol(item instanceof String s && !s.isEmpty() && s.length() <= 320);
                    emails.add((String) item);
                }
                Results.protocol(TAX_TYPES.contains(type) && number.matches("[0-9]{10}") && !emails.isEmpty());
                return new ProofTaxInvoice(type, number, List.copyOf(emails),
                    text(m, "company_name", true), text(m, "representative_name", false),
                    text(m, "business_type", true), text(m, "business_item", true),
                    text(m, "address", true), m.containsKey("address_detail") ? text(m, "address_detail", false) : null);
            }
            default -> throw MsgmcpException.protocol();
        }
    }
    private static String text(Map<String,Object> m, String key, boolean required) {
        String value = Json.string(m, key);
        Results.protocol(value.length() <= 2000 && (!required || !value.isBlank()));
        return value;
    }

    static ProofSettings proofSettings(Map<String,Object> m, String workspace) {
        fields(m, Set.of("workspace_id", "version", "settings", "verification_state"), Set.of("updated_at"));
        String id = Json.string(m, "workspace_id"), state = Json.string(m, "verification_state");
        long version = Json.number(m, "version");
        Results.protocol(id.equals(workspace) && version <= MAX && VERIFICATION.contains(state));
        Instant updated = m.containsKey("updated_at") ? Results.instant(Json.string(m, "updated_at")) : null;
        return new ProofSettings(id, version, method(m.get("settings")), state, updated);
    }

    static NotificationRecipient recipient(Object value) {
        Map<String,Object> m = Json.object(value);
        fields(m, Set.of("recipient_id", "name", "phone", "channels", "notify_enabled", "version"), Set.of("email"));
        String id = Json.string(m, "recipient_id"), name = Json.string(m, "name"), phone = Json.string(m, "phone");
        long version = Json.number(m, "version");
        Results.protocol(id.matches(RECIPIENT_ID) && !name.isEmpty() && name.length() <= 10
            && phone.matches("01[016789][0-9]{7,8}") && version >= 1 && version <= MAX);
        List<String> channels = new ArrayList<>();
        for (Object item : array(m.get("channels"), 4)) {
            Results.protocol(item instanceof String s && CHANNELS.contains(s) && !channels.contains(s));
            channels.add((String) item);
        }
        Results.protocol(!channels.isEmpty());
        return new NotificationRecipient(id, name, phone, optionalString(m, "email", EMAIL),
            List.copyOf(channels), flag(m, "notify_enabled"), version);
    }

    static NotificationRecipient recipientResult(Map<String,Object> m, String expectedId) {
        fields(m, Set.of("recipient"), Set.of());
        NotificationRecipient recipient = recipient(m.get("recipient"));
        Results.protocol(expectedId == null || recipient.recipientId().equals(expectedId));
        return recipient;
    }

    static NotificationRecipientList recipients(Map<String,Object> m) {
        fields(m, Set.of("recipients"), Set.of());
        List<NotificationRecipient> list = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : array(m.get("recipients"), 10)) {
            NotificationRecipient recipient = recipient(item);
            Results.protocol(seen.add(recipient.recipientId()));
            list.add(recipient);
        }
        return new NotificationRecipientList(List.copyOf(list));
    }
}
