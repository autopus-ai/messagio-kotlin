package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberCashInstrumentModels.*;

/**
 * The member half of the cash-instrument surface: the virtual account this workspace was
 * assigned (CIN20), and the confirmation certificate of its own completed refunds (CIN21).
 *
 * Both are reads. A member never provisions a pool account, matches a deposit, registers a
 * withdrawal consent or cancels a charge, so none of those nineteen operator rows is expressed
 * here. Neither answer is logged, cached or persisted by this client: both are returned to the
 * caller and nothing is retained.
 */
public final class MemberCashInstrumentApi {
    /** The route's bound on the name a certificate is issued to, in bytes. */
    private static final int NAME_BYTES = 60;
    private final MemberRoutes routes;
    MemberCashInstrumentApi(MemberRoutes routes) { this.routes = routes; }

    /**
     * CIN20. The route refuses any query string at all, so none is sent. The answer is the
     * deposit destination: the bank, the number and the holder name a member is entitled to.
     */
    public MemberVirtualAccount virtualAccount() {
        return MemberCashInstrumentResults.account(routes.read(routes.v1("/virtual-account")),
            routes.workspace());
    }

    /**
     * CIN21. The name and both window bounds are required by the route, so all three are the
     * caller's own and none is defaulted, rounded or widened here.
     */
    public RefundConfirmation refundConfirmations(RefundConfirmationQuery query) {
        MsgmcpException.require(query != null);
        String name = query.refundName();
        MsgmcpException.require(name != null && printable(name));
        Instant from = query.from();
        Instant to = query.to();
        MsgmcpException.require(from != null && to != null && to.isAfter(from));
        Map<String,String> values = new LinkedHashMap<>();
        values.put("refund_name", name);
        values.put("from", Inputs.time(from));
        values.put("to", Inputs.time(to));
        return MemberCashInstrumentResults.confirmation(
            routes.read(routes.v1("/refund-confirmations") + Inputs.query(values)), name);
    }

    /** The route's own rule: trimmed, non-empty, at most sixty bytes and free of controls. */
    private static boolean printable(String name) {
        if (!name.equals(name.strip()) || name.isEmpty()) return false;
        if (name.getBytes(StandardCharsets.UTF_8).length > NAME_BYTES) return false;
        return name.codePoints().noneMatch(Character::isISOControl);
    }
}
