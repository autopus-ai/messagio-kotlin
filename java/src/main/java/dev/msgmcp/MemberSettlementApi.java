package dev.msgmcp;

import java.util.List;
import static dev.msgmcp.MemberSettlementModels.*;

/**
 * The member half of the settlement surface: this workspace's monthly statements (STL04) and
 * the expiry schedule of its purchased balance (STL05).
 *
 * Both are bodyless reads with nothing to narrow: a member may only ask about the workspace its
 * session is scoped to, and the path states which one that is. Neither moves money and neither
 * retires an expired lot - the scheduled sweep does that - so a safe method stays safe.
 *
 * The operator half is deliberately absent. The per-period read, the close and the reopen are
 * operator routes a member session cannot reach, so the reopening records are not expressed
 * here: a member sees an unlock as the REOPENED state and the reopen count on its own
 * statement. Neither answer is logged, cached or persisted by this client.
 */
public final class MemberSettlementApi {
    private final MemberRoutes routes;
    MemberSettlementApi(MemberRoutes routes) { this.routes = routes; }

    /**
     * STL04. The route declares no query, so none is sent, and it answers the whole bounded
     * history in one body rather than a page.
     */
    public List<SettlementPeriod> periods() {
        return MemberSettlementResults.periods(
            routes.readArray(routes.v1("/settlement-periods")), routes.workspace());
    }

    /** STL05. */
    public PurchasedExpirySchedule purchasedBalanceExpiry() {
        return MemberSettlementResults.schedule(
            routes.read(routes.v1("/purchased-balance-expiry")), routes.workspace());
    }
}
