package dev.msgmcp;

import java.time.Instant;
import java.util.List;

/**
 * Public types for head 93's member rows: the statutory sender-number limit board (SLM01) and the
 * 소명 심사 request raised against one of its ceilings (SLM02).
 *
 * THE COUNTS ARE SUMMED BY 사업자 등록, NOT BY WORKSPACE. {@code registered} is every sender
 * number admitted under the whole business registration the reading workspace belongs to, which
 * is why a member can be refused a registration while its own workspace holds far fewer numbers
 * than the ceiling. {@link LimitScope} names the 명의 the sum was taken under.
 *
 * AN EXCEEDED STATE IS A CASE OF THE TYPE, NOT A FLAG ON IT. {@link SenderLimitRow} is sealed
 * over the two states, so a holder reading 한도 4 / 등록 6 is an {@link ExceededLimitRow} that
 * carries the excess itself. There is no {@code remaining} that had to be floored at zero, and no
 * way to build a within-limit row whose count is above its ceiling.
 *
 * THE RAISE IS OWNER/ADMIN ONLY. {@link SenderLimitRole} has no VIEWER case at all: a
 * viewer-shaped caller cannot be expressed, rather than discovering the gate as a 403.
 */
public final class MemberSenderLimitModels {
    private MemberSenderLimitModels() {}

    /** The two number types the matrix separates: 무선 and 유선. */
    public enum SenderNumberType { MOBILE, LANDLINE }

    /** The 명의 a ceiling is summed under. Both kinds aggregate above the workspace. */
    public enum LimitScope { ACCOUNT, COMPANY_REGISTRATION }

    /** The role the caller acts under on SLM02. There is deliberately no VIEWER. */
    public enum SenderLimitRole { OWNER, ADMIN }

    /**
     * One number type's row of the board. Sealed over the two states the regulation recognises:
     * inside the ceiling, or 기존 초과분 - already above it.
     */
    public sealed interface SenderLimitRow permits WithinLimitRow, ExceededLimitRow {
        SenderNumberType numberType();
        /** The statutory ceiling, with any granted excess already folded in. */
        long limit();
        /** Numbers registered across the whole 사업자 등록, never just this workspace. */
        long registered();
        /** The 종사자 수 an operator recorded from employment evidence; 0 when none is. */
        long recordedHeadcount();
        /** The excess a decided 소명 request granted. Append-only, so it never shrinks. */
        long grantedExcess();
        default boolean exceeded() { return this instanceof ExceededLimitRow; }
    }

    /** A row still inside its ceiling. {@code remaining} is what may still be registered. */
    public record WithinLimitRow(SenderNumberType numberType, long limit, long registered,
        long recordedHeadcount, long grantedExcess) implements SenderLimitRow {
        public WithinLimitRow { MsgmcpException.require(registered <= limit); }
        public long remaining() { return limit - registered; }
    }

    /**
     * A row whose registered count is above its ceiling. {@code over} is the truth the board
     * refuses to hide; nothing remains, so there is no remaining component to read as one.
     */
    public record ExceededLimitRow(SenderNumberType numberType, long limit, long registered,
        long recordedHeadcount, long grantedExcess) implements SenderLimitRow {
        public ExceededLimitRow { MsgmcpException.require(registered > limit); }
        public long over() { return registered - limit; }
    }

    /**
     * SLM01's answer: exactly two rows - 무선 and 유선 - summed over {@code scope}. The board
     * publishes the raisable {@code subjectId} and never the keyed aggregation digest behind it.
     */
    public record SenderLimitBoard(LimitScope scope, String subjectId, String branch,
        List<SenderLimitRow> rows) {
        public SenderLimitBoard { rows = List.copyOf(rows); }
    }

    /**
     * SLM02's request. The reason and the evidence reference are both required by contract: the
     * evidence is named here, never uploaded, and no default reason is invented by this client.
     */
    public record SenderLimitRaiseInput(String subjectType, String subjectId,
        SenderNumberType numberType, long requestedLimit, String evidenceId, String reason) {}

    /** SLM02's answer: the raised request as the operator adjudication queue recorded it. */
    public record SenderLimitRequest(String workspaceId, String requestId, String kind,
        String subjectType, String subjectId, String state, long version, String raisedBy,
        Instant raisedAt, String outcome) {}
}
