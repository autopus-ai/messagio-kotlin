package dev.msgmcp;

import java.time.Instant;

/**
 * Public value types for the explicit member OAuth consent routes (OCS01/OCS02). The receipt, the
 * caller envelope and the issued authorization code are credentials, so every record that carries
 * one redacts its own toString exactly as the rest of the client does.
 */
public final class MemberConsentModels {
    private MemberConsentModels() {}

    /** OCS01 body: the full authorization request the member is being asked to approve. */
    public record ConsentPreviewInput(String clientId, String redirectUri, String scope,
        String resource, String state, String codeChallenge) {
        @Override public String toString() { return "ConsentPreviewInput[redacted]"; }
    }

    /** OCS01 answer. The receipt binds the decision to this preview for its declared lifetime. */
    public record ConsentPreview(String receipt, String envelope, Instant expiresAt, String clientId,
        String clientType, String workspaceId, String scope, String resource, String redirectUri) {
        @Override public String toString() { return "ConsentPreview[redacted]"; }
    }

    /** OCS02 body: the receipt and envelope of one preview, plus the member's own answer. */
    public record ConsentDecisionInput(String receipt, String envelope, boolean allow) {
        @Override public String toString() { return "ConsentDecisionInput[redacted]"; }
    }

    /** The two declared arms of an answered decision, which are never collapsed into one bag. */
    public sealed interface ConsentDecision {
        String redirectUri();
        String state();
    }

    /** The allow arm: an authorization code was issued. */
    public record ConsentGranted(String redirectUri, String state, String code)
        implements ConsentDecision {
        @Override public String toString() { return "ConsentGranted[redacted]"; }
    }

    /** The denial arm: the declared access_denied error and no code. */
    public record ConsentDenied(String redirectUri, String state, String error)
        implements ConsentDecision {}
}
