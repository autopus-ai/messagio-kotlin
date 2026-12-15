package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Public types for head 80: the agency contract link (RAU01), the agency webhook (RAU02) and
 * the brand authority grant with its delegation, revocation and effective view (RAU03-RAU06).
 *
 * {@link RcsBrandPermission} is the closed vocabulary the contract declares. A grant names
 * permissions from it rather than taking free strings, so a permission this client does not
 * know is a refusal at the call rather than a request the server has to reject.
 *
 * {@link RcsAgencyWebhook} has no secret member, and that is the point: the route accepts the
 * shared secret exactly once on the write, stores only a digest and never projects it back, so
 * a read type with a secret field would be promising a value the surface cannot answer. The
 * secret lives on {@link RcsWebhookInput} alone.
 *
 * A grant is a durable row, never a role string. A revoked grant stays readable as history and
 * can never be revived, which is why {@link RcsAuthorityGrant#revokedAt()} is present rather
 * than the row being absent.
 */
public final class MemberRcsAuthorityModels {
    private MemberRcsAuthorityModels() {}

    /** The four permissions a grant may name, each with its wire label. */
    public enum RcsBrandPermission {
        BRAND_READ("brand:read"),
        BRAND_WRITE("brand:write"),
        CHATBOT_ADMIN("chatbot:admin"),
        TEMPLATE_WRITE("template:write");

        private final String wire;
        RcsBrandPermission(String wire) { this.wire = wire; }
        /** The label the contract publishes for this permission. */
        public String wire() { return wire; }
        /**
         * The permission one wire label names. An unrecognised label is a protocol failure: a
         * permission nobody can name is not one this client may report as held.
         */
        public static RcsBrandPermission of(String value) {
            for (RcsBrandPermission permission : values())
                if (permission.wire.equals(value)) return permission;
            throw MsgmcpException.protocol();
        }
    }

    /**
     * The confirmed agency contract. {@code contractRef} is the provider's own immutable
     * reference: it is recorded on confirmation and is never rewritten, and no request of this
     * family carries one, so nothing here can assert a relationship into existence.
     */
    public record RcsAgencyContract(String agencyId, String corpRegNum, String contractRef,
        Instant confirmedAt) {}

    /** The stored webhook. There is deliberately no secret member on this type. */
    public record RcsAgencyWebhook(String agencyId, String corpRegNum, String endpoint,
        Instant updatedAt, String updatedBy) {}

    /** The webhook write. The secret is stated once here and can never be read back. */
    public record RcsWebhookInput(String endpoint, String secret) {}

    /**
     * One grant. Depth zero is a grant the owner originated and names no parent; depth one is
     * a delegation and names the grant it came from. A revoked grant keeps both revocation
     * members, because the row remains history rather than disappearing.
     */
    public record RcsAuthorityGrant(String id, String brandId, String agencyId,
        String corpRegNum, String granterAccountId, String granteeAccountId,
        Optional<String> parentId, int depth, List<RcsBrandPermission> permissions,
        Instant grantedAt, Instant expiresAt, Optional<Instant> revokedAt,
        Optional<String> revokedBy) {
        public RcsAuthorityGrant { permissions = List.copyOf(permissions); }
    }

    /**
     * A grant or delegation request. The granter is absent on purpose: it is the authenticated
     * member, and a member able to name it would be choosing an actor.
     */
    public record RcsGrantInput(String agencyId, String corpRegNum, String granteeAccountId,
        List<RcsBrandPermission> permissions, Instant expiresAt) {
        public RcsGrantInput { permissions = List.copyOf(permissions); }
    }

    /**
     * What the caller itself may do over one brand right now. An empty list is an answer - it
     * is what a caller whose parent grant was just revoked sees - not an absence.
     */
    public record RcsBrandAuthority(String brandId, List<RcsBrandPermission> permissions) {
        public RcsBrandAuthority { permissions = List.copyOf(permissions); }
    }
}
