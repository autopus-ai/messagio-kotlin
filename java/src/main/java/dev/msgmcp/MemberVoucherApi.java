package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberVoucherModels.*;

/**
 * The member half of the voucher surface: the two redemption phases of a code the member
 * already holds, and the granted-credit read (VPR01, VPR02).
 *
 * Registration and use are two methods, not one method with a phase argument, because use is
 * the phase that grants money and must not be reachable by a caller that meant to register.
 * The route declares no idempotency key, so none is sent and none is minted; an uncertain
 * outcome is raised to the caller, who reads the bucket back with {@link #grantedCredit()}. It
 * is never sent again from here.
 */
public final class MemberVoucherApi {
    private final MemberRoutes routes;
    MemberVoucherApi(MemberRoutes routes) { this.routes = routes; }

    /**
     * Normalises a code the way a human reads one off a printed coupon: any case, with the
     * spaces or hyphens they insert. Nothing is guessed - no character is substituted and no
     * length is padded - and each way a code can be wrong is its own refusal.
     */
    public static String normaliseCode(String code) {
        if (code == null) throw new VoucherCodeRefused(VoucherCodeRefusal.REQUIRED);
        String compact = code.replaceAll("[\\s-]+", "").toUpperCase(java.util.Locale.ROOT);
        if (compact.isEmpty()) throw new VoucherCodeRefused(VoucherCodeRefusal.REQUIRED);
        if (compact.length() != 12) throw new VoucherCodeRefused(VoucherCodeRefusal.LENGTH);
        if (!compact.matches(MemberVoucherResults.CODE))
            throw new VoucherCodeRefused(VoucherCodeRefusal.CHARSET);
        return compact;
    }

    /**
     * VPR01, phase REGISTER: claim the code for this workspace. No credit moves yet; the answer
     * is the claimed coupon.
     */
    public VoucherCoupon registerVoucherCoupon(String code) {
        return MemberVoucherResults.coupon(redeem(code, "REGISTER"));
    }

    /**
     * VPR01, phase USE: spend the registered claim. This is the phase that grants credit, and
     * the answer is the whole granted-credit bucket.
     */
    public GrantedCredit useVoucherCoupon(String code) {
        return MemberVoucherResults.grantedCredit(redeem(code, "USE"));
    }

    /** VPR02. The route declares no query and no body, so neither is sent. */
    public GrantedCredit grantedCredit() {
        return MemberVoucherResults.grantedCredit(routes.read(routes.v1("/granted-credit")));
    }

    private Map<String,Object> redeem(String code, String phase) {
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("code", normaliseCode(code));
        payload.put("phase", phase);
        return routes.accept(routes.v1("/voucher-redemptions"), "POST", Json.write(payload),
            null, 4096, 200).body();
    }
}
