package dev.msgmcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import static dev.msgmcp.MemberSettlementModels.*;

/**
 * Projections for the two member settlement rows. An undeclared field is ignored; a missing
 * required one, a statement that does not balance or an expiry schedule that contradicts its own lots is
 * a protocol failure rather than a silently reinterpreted value. No amount is rescaled.
 */
final class MemberSettlementResults {
    private MemberSettlementResults() {}
    private static final Set<String> PERIOD_REQUIRED = Set.of("workspace_id", "period_year",
        "period_month", "state", "opening_purchased_krw", "opening_granted_krw", "payments_krw",
        "grants_krw", "usage_purchased_krw", "usage_granted_krw", "refunds_krw",
        "refund_fees_krw", "expiry_purchased_krw", "expiry_granted_krw",
        "closing_purchased_krw", "closing_granted_krw", "reopen_count", "version");
    private static final Set<String> PERIOD_FIELDS =
        union(PERIOD_REQUIRED, Set.of("closed_at", "closed_actor", "closed_by"));
    private static final Set<String> SCHEDULE_REQUIRED = Set.of("workspace_id",
        "purchased_balance_krw", "expiry_years", "notice_lead_days", "lots");
    private static final Set<String> SCHEDULE_FIELDS = Set.of("workspace_id",
        "purchased_balance_krw", "expiry_years", "notice_lead_days", "lots", "next_expiry_at");
    private static final Set<String> LOT_FIELDS = Set.of("id", "charge_ref", "amount_krw",
        "remaining_krw", "charged_at", "expires_at", "pre_expiry_notice_sent");

    private static Set<String> union(Set<String> first, Set<String> second) {
        Set<String> all = new java.util.HashSet<>(first);
        all.addAll(second);
        return Set.copyOf(all);
    }

    private static void fields(Map<String,Object> m, Set<String> required, Set<String> declared) {
        Results.protocol(m.keySet().containsAll(required));
    }

    static List<SettlementPeriod> periods(List<Object> rows, String workspace) {
        Results.protocol(rows.size() <= 120);
        List<SettlementPeriod> periods = new ArrayList<>();
        for (Object row : rows) periods.add(period(Json.object(row), workspace));
        return List.copyOf(periods);
    }

    static SettlementPeriod period(Map<String,Object> m, String workspace) {
        fields(m, PERIOD_REQUIRED, PERIOD_FIELDS);
        Results.protocol(workspace.equals(Json.string(m, "workspace_id")));
        long year = Json.number(m, "period_year");
        long month = Json.number(m, "period_month");
        Results.protocol(year >= 2000 && year <= 2999 && month >= 1 && month <= 12);
        SettlementState state;
        try {
            state = SettlementState.valueOf(Json.string(m, "state"));
        } catch (IllegalArgumentException e) {
            throw MsgmcpException.protocol();
        }
        long openPurchased = Json.signedNumber(m, "opening_purchased_krw");
        long openGranted = Json.signedNumber(m, "opening_granted_krw");
        long payments = Json.number(m, "payments_krw");
        long grants = Json.number(m, "grants_krw");
        long usagePurchased = Json.number(m, "usage_purchased_krw");
        long usageGranted = Json.number(m, "usage_granted_krw");
        long refunds = Json.number(m, "refunds_krw");
        long fees = Json.number(m, "refund_fees_krw");
        long expiryPurchased = Json.number(m, "expiry_purchased_krw");
        long expiryGranted = Json.number(m, "expiry_granted_krw");
        long closePurchased = Json.signedNumber(m, "closing_purchased_krw");
        long closeGranted = Json.signedNumber(m, "closing_granted_krw");
        // The identity is verified, never used to derive either side: a second formula could
        // disagree with the server's at a boundary, and then neither figure would be the
        // statement. The refund net and the retained fee both leave the purchased bucket.
        Results.protocol(closePurchased == openPurchased + payments - usagePurchased - refunds
            - fees - expiryPurchased);
        Results.protocol(closeGranted == openGranted + grants - usageGranted - expiryGranted);
        long reopens = Json.number(m, "reopen_count");
        Results.protocol(state != SettlementState.REOPENED || reopens >= 1);
        Results.protocol(state != SettlementState.OPEN || reopens == 0);
        long version = Json.number(m, "version");
        Results.protocol(version >= 1);
        // A close is dated by whoever made it: half an answer is not an answer.
        boolean closed = m.containsKey("closed_at");
        Results.protocol(closed == m.containsKey("closed_actor"));
        Optional<java.time.Instant> at = Optional.empty();
        Optional<SettlementCloseActor> actor = Optional.empty();
        if (closed) {
            Results.protocol(state != SettlementState.OPEN);
            at = Optional.of(Results.timestamp(Json.string(m, "closed_at")));
            try {
                actor = Optional.of(SettlementCloseActor.valueOf(Json.string(m, "closed_actor")));
            } catch (IllegalArgumentException e) {
                throw MsgmcpException.protocol();
            }
        }
        Optional<String> by = Optional.empty();
        if (m.containsKey("closed_by")) {
            // The closing operator is named only where an operator did the closing.
            Results.protocol(actor.orElse(null) == SettlementCloseActor.OPERATOR);
            String name = Json.string(m, "closed_by");
            Results.protocol(!name.isEmpty() && name.length() <= 128);
            by = Optional.of(name);
        }
        return new SettlementPeriod(Json.string(m, "workspace_id"), (int) year, (int) month,
            state, openPurchased, openGranted, payments, grants, usagePurchased, usageGranted,
            refunds, fees, expiryPurchased, expiryGranted, closePurchased, closeGranted,
            reopens, version, at, actor, by);
    }

    static PurchasedExpirySchedule schedule(Map<String,Object> m, String workspace) {
        fields(m, SCHEDULE_REQUIRED, SCHEDULE_FIELDS);
        Results.protocol(workspace.equals(Json.string(m, "workspace_id")));
        // The two policy constants are the contract's own; a different one is a different
        // product, not a value to be carried through.
        Results.protocol(Json.number(m, "expiry_years") == 5L);
        Results.protocol(Json.number(m, "notice_lead_days") == 30L);
        Object rows = m.get("lots");
        Results.protocol(rows instanceof List<?> && ((List<?>) rows).size() <= 500);
        List<PurchasedExpiryLot> lots = new ArrayList<>();
        java.time.Instant previous = null;
        for (Object row : (List<?>) rows) {
            PurchasedExpiryLot lot = lot(Json.object(row));
            // Spend order is the death order, as the route declares it.
            Results.protocol(previous == null || !lot.expiresAt().isBefore(previous));
            previous = lot.expiresAt();
            lots.add(lot);
        }
        Optional<java.time.Instant> next = Optional.empty();
        if (m.containsKey("next_expiry_at")) {
            java.time.Instant stated = Results.timestamp(Json.string(m, "next_expiry_at"));
            // The stated instant is one of the listed lots', never a figure of this client's.
            Results.protocol(lots.stream().anyMatch(lot -> lot.expiresAt().equals(stated)));
            next = Optional.of(stated);
        }
        return new PurchasedExpirySchedule(Json.string(m, "workspace_id"),
            Json.number(m, "purchased_balance_krw"), 5, 30, next, lots);
    }

    private static PurchasedExpiryLot lot(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(LOT_FIELDS));
        String id = Json.string(m, "id");
        String reference = Json.string(m, "charge_ref");
        Results.protocol(!id.isEmpty() && id.length() <= 128);
        Results.protocol(!reference.isEmpty() && reference.length() <= 128);
        long amount = Json.number(m, "amount_krw");
        long remaining = Json.number(m, "remaining_krw");
        // A listed lot still has something left, and never more than was charged.
        Results.protocol(amount >= 1 && remaining >= 1 && remaining <= amount);
        java.time.Instant charged = Results.timestamp(Json.string(m, "charged_at"));
        java.time.Instant expires = Results.timestamp(Json.string(m, "expires_at"));
        Results.protocol(charged.isBefore(expires));
        Object notified = m.get("pre_expiry_notice_sent");
        Results.protocol(notified instanceof Boolean);
        return new PurchasedExpiryLot(id, reference, amount, remaining, charged, expires,
            (Boolean) notified);
    }
}
