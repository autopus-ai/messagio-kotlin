package dev.msgmcp;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberRcsAuthorityModels.*;

/**
 * Head 80's member surface: the agency contract link (RAU01), the agency webhook (RAU02), the
 * brand authority grants with their delegation and revocation (RAU03-RAU05) and the caller's
 * own effective authority (RAU06).
 *
 * Authority is not uniform across these rows and this client does not pretend it is: the
 * workspace owner originates a grant and confirms a contract, an account that already holds
 * authority reads and delegates, and the rule is enforced where the membership row and the
 * grant row are both locked. A refusal arrives as the authority_conflict code.
 *
 * Confirming a contract carries no body: everything recorded comes from the provider's answer,
 * so there is no input able to state a contract reference. The webhook secret is carried once
 * on the write and never appears on the read type. The listing answers a list, not one row.
 *
 * No route of this family declares an idempotency key, so none is sent and no uncertain
 * outcome is retried; read the grants back instead.
 */
public final class MemberRcsAuthorityApi {
    /** The declared request bound of every bodied head-80 route. */
    private static final int REQUEST_BYTES = 8192;
    private final MemberRoutes routes;
    MemberRcsAuthorityApi(MemberRoutes routes) { this.routes = routes; }

    /** RAU01 GET. */
    public RcsAgencyContract agencyContract(String connectionId, String agencyId, String corpRegNum) {
        return MemberRcsAuthorityResults.contract(
            routes.read(agency(connectionId, agencyId, corpRegNum, "/contract")),
            agencyId, corpRegNum);
    }

    /** RAU01 POST. Bodyless: the provider's answer is the whole of what is recorded. */
    public RcsAgencyContract confirmAgencyContract(String connectionId, String agencyId, String corpRegNum) {
        String url = agency(connectionId, agencyId, corpRegNum, "/contract");
        return MemberRcsAuthorityResults.contract(
            routes.mutate(url, "POST", null, null, 200), agencyId, corpRegNum);
    }

    /** RAU02 GET. The endpoint and who last set it; the secret is not part of the answer. */
    public RcsAgencyWebhook agencyWebhook(String connectionId, String agencyId, String corpRegNum) {
        return MemberRcsAuthorityResults.webhook(
            routes.read(agency(connectionId, agencyId, corpRegNum, "/webhook")),
            agencyId, corpRegNum);
    }

    /**
     * RAU02 PUT. The secret is stated exactly once. A caller that loses it mints a new one:
     * the answer cannot contain it and only a digest is stored.
     */
    public RcsAgencyWebhook replaceAgencyWebhook(String connectionId, String agencyId,
            String corpRegNum, RcsWebhookInput input) {
        MsgmcpException.require(input != null);
        endpoint(input.endpoint());
        String secret = input.secret();
        MsgmcpException.require(secret != null && secret.length() >= 32 && secret.length() <= 256);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("endpoint", input.endpoint());
        body.put("secret", secret);
        String url = agency(connectionId, agencyId, corpRegNum, "/webhook");
        return MemberRcsAuthorityResults.webhook(
            routes.accept(url, "PUT", Json.write(body), null, REQUEST_BYTES, 200).body(),
            agencyId, corpRegNum);
    }

    /** RAU03 GET. A collection answer stays a list, revoked grants included as history. */
    public List<RcsAuthorityGrant> listBrandAuthority(String connectionId, String brandId) {
        return MemberRcsAuthorityResults.grants(routes.read(brand(connectionId, brandId, "")), brandId);
    }

    /** RAU03 POST. Originating a grant answers the brand's grants as they now stand. */
    public List<RcsAuthorityGrant> grantBrandAuthority(String connectionId, String brandId,
            RcsGrantInput input) {
        String url = brand(connectionId, brandId, "");
        return MemberRcsAuthorityResults.grants(
            routes.accept(url, "POST", grantBody(input), null, REQUEST_BYTES, 200).body(), brandId);
    }

    /**
     * RAU04. Delegating from a grant the caller holds. A delegate cannot name a permission it
     * does not hold, cannot grant to itself or back to the owner and cannot outlive its
     * parent: all three are the domain's refusals, not guesses made here.
     */
    public RcsAuthorityGrant delegateBrandAuthority(String connectionId, String brandId,
            String grantId, RcsGrantInput input) {
        String url = brand(connectionId, brandId, "/" + Inputs.segment(grantId) + "/delegations");
        return MemberRcsAuthorityResults.grant(
            routes.accept(url, "POST", grantBody(input), null, REQUEST_BYTES, 200).body(), brandId);
    }

    /**
     * RAU05. Revoking answers the revoked grant. It is terminal: the row stays readable and
     * every descendant becomes ineffective in the same instant.
     */
    public RcsAuthorityGrant revokeBrandAuthority(String connectionId, String brandId, String grantId) {
        String url = brand(connectionId, brandId, "/" + Inputs.segment(grantId));
        return MemberRcsAuthorityResults.grant(
            routes.mutate(url, "DELETE", null, null, 200), brandId);
    }

    /** RAU06. The caller's own view of the check every brand operation makes. */
    public RcsBrandAuthority effectiveBrandAuthority(String connectionId, String brandId) {
        return MemberRcsAuthorityResults.effective(
            routes.read(brand(connectionId, brandId, "/self")), brandId);
    }

    private String grantBody(RcsGrantInput input) {
        MsgmcpException.require(input != null);
        String agency = input.agencyId();
        MsgmcpException.require(agency != null && !agency.isEmpty() && agency.length() <= 64);
        String corp = input.corpRegNum();
        MsgmcpException.require(corp != null && corp.matches("[0-9]{10}"));
        String grantee = input.granteeAccountId();
        MsgmcpException.require(grantee != null && !grantee.isEmpty() && grantee.length() <= 128);
        List<RcsBrandPermission> permissions = input.permissions();
        MsgmcpException.require(permissions != null && !permissions.isEmpty());
        MsgmcpException.require(new LinkedHashSet<>(permissions).size() == permissions.size());
        Instant expires = input.expiresAt();
        MsgmcpException.require(expires != null);
        List<Object> labels = new ArrayList<>();
        for (RcsBrandPermission permission : permissions) labels.add(permission.wire());
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("agency_id", agency);
        body.put("corp_reg_num", corp);
        body.put("grantee_account_id", grantee);
        body.put("permissions", labels);
        body.put("expires_at", Inputs.time(expires));
        return Json.write(body);
    }

    /** The boundary refuses a non-https, credential-bearing or query-bearing endpoint. */
    private static void endpoint(String value) {
        MsgmcpException.require(value != null && value.length() <= 2048);
        URI uri = URI.create(value);
        MsgmcpException.require("https".equals(uri.getScheme()));
        MsgmcpException.require(uri.getHost() != null && uri.getUserInfo() == null);
        MsgmcpException.require(uri.getQuery() == null && uri.getFragment() == null);
    }

    private String agency(String connectionId, String agencyId, String corpRegNum, String suffix) {
        MsgmcpException.require(corpRegNum != null && corpRegNum.matches("[0-9]{10}"));
        return routes.v1("/rcs/connections/" + Inputs.segment(connectionId) + "/agencies/"
            + Inputs.segment(agencyId) + "/corporations/" + corpRegNum + suffix);
    }

    private String brand(String connectionId, String brandId, String suffix) {
        MsgmcpException.require(brandId != null && brandId.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,12}"));
        return routes.v1("/rcs/connections/" + Inputs.segment(connectionId) + "/brands/"
            + Inputs.segment(brandId) + "/authority" + suffix);
    }
}
