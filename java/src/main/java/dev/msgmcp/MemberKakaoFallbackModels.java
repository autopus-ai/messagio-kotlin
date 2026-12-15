package dev.msgmcp;

import java.util.List;

/**
 * Public types for the locally reachable half of head 72: the Kakao-to-SMS fallback of a
 * brand-message template (KBF09-KBF11) and the batch sender-number update (KBF12).
 *
 * The body is untemplated: it is sent exactly as configured and nothing renders a variable in
 * it. Images belong to the MMS fallback alone. An absent advertising flag means true on the
 * server, so {@link KakaoFallbackInput#advertising()} is a nullable Boolean rather than a
 * primitive: a null travels omitted instead of being defaulted here.
 *
 * The advertising trio - unsubscribe number, unsubscribe code and company name - is carried and
 * surfaced and never required. That is the reference's behaviour and an open user decision, so
 * no local enforcement is added. The sender-number pattern, the batch scan cap and every price
 * code are server-side configuration and are not restated here.
 *
 * An absent optional member is null.
 */
public final class MemberKakaoFallbackModels {
    private MemberKakaoFallbackModels() {}

    /** The SMS family a fallback may use. Images are MMS-only. */
    public enum KakaoFallbackChannel { SMS, LMS, MMS }

    /** Whether the stored row configures one template or a whole template group. */
    public enum KakaoFallbackScope { TEMPLATE, TEMPLATE_GROUP }

    /** The fallback to configure. A null advertising flag is omitted from the request. */
    public record KakaoFallbackInput(KakaoFallbackChannel channel, String senderNumber,
        String body, String title, Boolean advertising, List<String> images,
        String unsubscribeNumber, String unsubscribeCode, String companyName) {
        /** The minimal fallback: a channel, a sender number and the untemplated body. */
        public static KakaoFallbackInput of(KakaoFallbackChannel channel, String senderNumber,
                String body) {
            return new KakaoFallbackInput(channel, senderNumber, body, null, null, null, null,
                null, null);
        }
    }

    /**
     * The stored fallback row. The advertising flag is always present in an answer, and so is
     * {@code advertisingCompliance}: the server's own judgement of the advertising label,
     * naming which of the three required elements are still missing. While its
     * {@code enforced} flag is false an incomplete label was stored, accepted and still sends.
     */
    public record KakaoFallback(String id, String workspaceId, KakaoFallbackScope scope,
        String templateId, String templateGroupKey, KakaoFallbackChannel channel,
        String senderNumber, String body, String title, boolean advertising,
        List<String> images, String unsubscribeNumber, String unsubscribeCode,
        String companyName, Models.AdvertisingCompliance advertisingCompliance) {}
}
