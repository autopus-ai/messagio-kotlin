package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberRechargeModels.*;

/**
 * The member auto-recharge surface: the setting read, the compare-and-set write and the attempt
 * history (ARC01, ARC02, ARC03).
 *
 * This surface debits a stored instrument, so nothing is minted or defaulted: the caller states
 * the status, both amounts, the version it expects to replace and its own idempotency key. The
 * declared bounds are checked before the request. No attempt can be started, repeated or settled
 * from here; a debit only ever happens on the server's own schedule.
 */
public final class MemberRechargeApi {
    private final MemberRoutes routes;
    MemberRechargeApi(MemberRoutes routes) { this.routes = routes; }

    /** ARC01. */
    public AutoRechargeSetting autoRechargeSetting() {
        return MemberRechargeResults.setting(routes.read(routes.v1("/auto-recharge-settings")));
    }

    /**
     * ARC02: replaces the setting at the version the caller expects. An uncertain outcome is
     * raised to the caller, who reads the setting back; it is never sent again from here.
     */
    public AutoRechargeSetting replaceAutoRechargeSetting(AutoRechargeInput input, String idempotencyKey) {
        MsgmcpException.require(input != null && input.status() != null);
        MsgmcpException.require(input.minimumBalanceKrw() >= MemberRechargeResults.MINIMUM_FLOOR
            && input.minimumBalanceKrw() <= MemberRechargeResults.MINIMUM_CEILING);
        MsgmcpException.require(input.chargeAmountKrw() >= MemberRechargeResults.CHARGE_FLOOR
            && input.chargeAmountKrw() <= MemberRechargeResults.CHARGE_CEILING);
        MsgmcpException.require(input.expectedVersion() >= 0
            && input.expectedVersion() <= 9007199254740991L);
        Inputs.visible(idempotencyKey, 128);
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("status", input.status().name());
        payload.put("minimum_balance_krw", input.minimumBalanceKrw());
        payload.put("charge_amount_krw", input.chargeAmountKrw());
        payload.put("expected_version", input.expectedVersion());
        return MemberRechargeResults.setting(routes.accept(routes.v1("/auto-recharge-settings"),
            "PUT", Json.write(payload), idempotencyKey, 4096, 200).body());
    }

    /** ARC03. The route declares no query, so none is sent. */
    public AutoRechargeAttemptPage listAutoRechargeAttempts() {
        return MemberRechargeResults.attempts(routes.read(routes.v1("/auto-recharge-attempts")));
    }
}
