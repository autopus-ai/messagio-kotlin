package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.Map;
import static dev.msgmcp.MemberSenderLimitModels.*;

/**
 * Head 93's member surface: the holder's own statutory sender-number limit board (SLM01) and the
 * 소명 심사 request raised against one of its ceilings (SLM02).
 *
 * NEITHER METHOD REGISTERS, RETIRES OR APPROVES A NUMBER. The ceiling is enforced inside the
 * sender family's own submitting transaction and an excess is granted by an operator decision;
 * these two read a board and ask a question.
 *
 * THE COUNTS ARE 사업자 단위 합산. {@code registered} covers the whole business registration, not
 * the reading workspace, which is why a refusal can arrive while this workspace holds far fewer
 * numbers than the ceiling. An exceeded holder reads its real numbers through
 * {@link ExceededLimitRow}: nothing is rounded down to the ceiling.
 *
 * THE TWO ROWS DO NOT CARRY THE SAME AUTHORITY. The board is a membership read any role of the
 * named workspace may perform; the raise is the sender family's OWNER/ADMIN gate, so it takes a
 * {@link SenderLimitRole} - which has no VIEWER case - instead of letting a viewer discover the
 * gate as a 403. Its declared refusals reach the caller as their own codes:
 * 409 {@code sender_number_limit_reached}, 409 {@code sender_number_limit_request_conflict} and
 * 422 {@code sender_number_limit_policy_unstated}, which is an unstated deployment policy and not
 * a validation failure.
 *
 * DECIDING IS NOT HERE, AND NEITHER IS THE HEADCOUNT. The adjudication and the recorded 종사자
 * 수 are operator-audience rows outside the customer API, so no method of this client
 * mentions either.
 */
public final class MemberSenderLimitApi {
    /** The declared request bound of the raise. */
    private static final int RAISE_BYTES = 2048;
    private final MemberRoutes routes;
    MemberSenderLimitApi(MemberRoutes routes) { this.routes = routes; }

    private String base() { return routes.v1("/sender-number-limits"); }

    /**
     * SLM01. Any role of the named workspace. The answer carries the raisable subject id, so the
     * raise below never needs an identifier the member had to find elsewhere.
     */
    public SenderLimitBoard senderNumberLimits() {
        return MemberSenderLimitResults.board(routes.read(base()));
    }

    /** SLM02 without an idempotency key. The route declares the key in the body, not a header. */
    public SenderLimitRequest raiseNumberLimitRequest(SenderLimitRole role,
            SenderLimitRaiseInput input) {
        return raise(role, input, null);
    }

    /** SLM02 with the caller's own key. None is ever minted here. */
    public SenderLimitRequest raiseNumberLimitRequest(SenderLimitRole role,
            SenderLimitRaiseInput input, String idempotencyKey) {
        MsgmcpException.require(idempotencyKey != null);
        Inputs.visible(idempotencyKey, 128);
        return raise(role, input, idempotencyKey);
    }

    private SenderLimitRequest raise(SenderLimitRole role, SenderLimitRaiseInput input,
            String idempotencyKey) {
        // The role is stated by the caller and is never inferred from the session: this client
        // reads no role it was not told, and a VIEWER cannot be expressed at all.
        MsgmcpException.require(role != null && input != null);
        Inputs.visible(input.subjectType(), 32);
        Inputs.visible(input.subjectId(), 128);
        Inputs.visible(input.evidenceId(), 128);
        MsgmcpException.require(input.numberType() != null && input.requestedLimit() >= 1);
        MsgmcpException.require(input.reason() != null && !input.reason().isEmpty()
            && input.reason().length() <= 200);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("subject_type", input.subjectType());
        body.put("subject_id", input.subjectId());
        body.put("number_type", input.numberType().name());
        body.put("requested_limit", input.requestedLimit());
        body.put("evidence_id", input.evidenceId());
        body.put("reason", input.reason());
        if (idempotencyKey != null) body.put("idempotency_key", idempotencyKey);
        return MemberSenderLimitResults.request(routes.accept(base() + "/requests", "POST",
            Json.write(body), null, RAISE_BYTES, 201).body());
    }
}
