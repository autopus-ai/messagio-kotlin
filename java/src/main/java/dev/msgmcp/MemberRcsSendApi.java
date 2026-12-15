package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import static dev.msgmcp.MemberRcsSendModels.*;

/**
 * The one member RCS acceptance row (RCS01). Every other RCS route in this client administers a
 * brand, a chatbot or a template; this is the row that sends, and it spends money.
 *
 * The caller's own idempotency key is required, nothing is retried here, and no outcome is ever
 * reinterpreted: an unknown provider outcome is reported as unknown and must never be
 * resubmitted under a new key.
 */
public final class MemberRcsSendApi {
    /** The route's declared body bound. */
    private static final int BODY_BYTES = 8192;
    /** The declared body length, in characters, as the request schema states it. */
    private static final int TEXT_LENGTH = 2000;
    private static final Set<String> RESULT_REQUIRED = Set.of("message_id", "status",
        "recipient_mask", "provider_outcome", "replayed");
    private static final Set<String> RESULT_FIELDS = Set.of("message_id", "status",
        "recipient_mask", "provider_outcome", "replayed", "provider_message_id");
    private final MemberRoutes routes;
    MemberRcsSendApi(MemberRoutes routes) { this.routes = routes; }

    /**
     * RCS01. The key is the caller's and is sent as the declared header; no value in the body
     * is defaulted, because a classification, a sender and a brand are business values only
     * the caller can state.
     */
    public RcsSendResult send(RcsSendInput input, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        return result(routes.accept(routes.v1("/rcs/messages"), "POST", body(input),
            idempotencyKey, BODY_BYTES, 202).body());
    }

    private static String body(RcsSendInput input) {
        MsgmcpException.require(input != null && input.classification() != null);
        MsgmcpException.require(input.senderId() != null && input.brandId() != null);
        Inputs.visible(input.senderId(), 128);
        Inputs.visible(input.brandId(), 128);
        MsgmcpException.require(Inputs.e164(input.recipient()));
        String text = input.body();
        MsgmcpException.require(text != null && !text.isEmpty()
            && text.length() <= TEXT_LENGTH
            && text.codePoints().noneMatch(Character::isISOControl));
        // The template pair is all or nothing, exactly as the route declares it.
        MsgmcpException.require((input.messagebaseId() == null) == (input.productCode() == null));
        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("sender_id", input.senderId());
        payload.put("recipient", input.recipient());
        payload.put("body", text);
        payload.put("brand_id", input.brandId());
        payload.put("classification", input.classification().name());
        if (input.messagebaseId() != null) {
            Inputs.visible(input.messagebaseId(), 128);
            MsgmcpException.require(input.productCode().matches("[A-Za-z0-9_.-]{1,32}"));
            payload.put("messagebase_id", input.messagebaseId());
            payload.put("product_code", input.productCode());
        }
        if (input.scheduledAt() != null) payload.put("scheduled_at", Inputs.time(input.scheduledAt()));
        String json = Json.write(payload);
        MsgmcpException.require(json.getBytes(StandardCharsets.UTF_8).length <= BODY_BYTES);
        return json;
    }

    private static RcsSendResult result(Map<String,Object> m) {
        Results.protocol(m.keySet().containsAll(RESULT_REQUIRED));
        String id = Json.string(m, "message_id");
        Results.protocol(!id.isEmpty() && id.length() <= 128 && id.matches("[!-~]+"));
        Results.protocol("accepted".equals(Json.string(m, "status")));
        String mask = Json.string(m, "recipient_mask");
        Results.protocol(mask.matches("\\*{8}[0-9]{4}"));
        RcsProviderOutcome outcome = RcsProviderOutcome.of(Json.string(m, "provider_outcome"));
        Object replayed = m.get("replayed");
        Results.protocol(replayed instanceof Boolean);
        // A replay makes no attempt, so it can never carry an outcome this request produced.
        Results.protocol(!((Boolean) replayed) || outcome != RcsProviderOutcome.OUTCOME_UNKNOWN);
        Optional<String> provider = Optional.empty();
        if (m.containsKey("provider_message_id")) {
            // The provider's identifier exists only where the provider actually answered.
            Results.protocol(outcome == RcsProviderOutcome.ACCEPTED_RECEIPT);
            String value = Json.string(m, "provider_message_id");
            Results.protocol(!value.isEmpty() && value.length() <= 128);
            provider = Optional.of(value);
        }
        return new RcsSendResult(id, mask, outcome, (Boolean) replayed, provider,
            outcome == RcsProviderOutcome.ACCEPTED_RECEIPT,
            outcome == RcsProviderOutcome.OUTCOME_UNKNOWN);
    }
}
