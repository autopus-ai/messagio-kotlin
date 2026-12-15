package dev.msgmcp;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import static dev.msgmcp.Models.*;

/**
 * The closed projection of the single-message detail the status route serves on a deployment
 * that carries the channel-aware boundary: the safe list row plus the facts the stored row
 * holds. It reports no content - the body is a byte count, exactly as the list reports it - and
 * no provider identity or reachable recipient.
 *
 * The body-byte ceiling is the contract's own per-channel bound, read from the generated
 * {@link MessageChannels} table rather than restated here, so a row over its channel's limit is
 * refused rather than clamped.
 */
final class MessageDetailResults {
    private MessageDetailResults() {}
    private static final Set<String> REQUIRED = Set.of("message_id", "state", "resolved_type",
        "mode", "recipient_mask", "title_bytes", "body_bytes", "media_count", "created_at",
        "channel", "classification");

    static MessageDetail detail(Map<String,Object> m) {
        // Members a newer server adds are tolerated; every declared one keeps its checks.
        Results.protocol(m.keySet().containsAll(REQUIRED));
        String id = Json.string(m, "message_id");
        Results.protocol(!id.isEmpty() && id.length() <= 128 && id.matches("[!-~]+"));
        String state = Json.string(m, "state");
        Results.protocol(Inputs.STATES.contains(state));
        MessageType type = Results.type(m);
        String mode = Json.string(m, "mode");
        Results.protocol(mode.equals("NORMAL") || mode.equals("TEST"));
        String mask = Json.string(m, "recipient_mask");
        Results.protocol(mask.matches("\\*{8}[0-9]{4}"));
        String channel = Json.string(m, "channel");
        // The channel and the resolved type are one axis spelled twice; two answers that
        // disagreed would leave the caller choosing which one the row was sent on.
        Results.protocol(channel.equals(type.name().toLowerCase(java.util.Locale.ROOT)));
        String classification = Json.string(m, "classification");
        Results.protocol(classification.equals("transactional")
            || classification.equals("advertisement"));
        long title = Json.number(m, "title_bytes");
        Results.protocol(title <= 64);
        long body = Json.number(m, "body_bytes");
        Integer ceiling = MessageChannels.BODY_BYTE_CEILINGS.get(type.name());
        Results.protocol(ceiling != null && body >= 1 && body <= ceiling);
        long media = Json.number(m, "media_count");
        Results.protocol(media <= 1);
        Optional<String> group = Optional.empty();
        if (m.containsKey("message_group_id")) {
            String value = Json.string(m, "message_group_id");
            Results.protocol(!value.isEmpty() && value.length() <= 128 && value.matches("[!-~]+"));
            group = Optional.of(value);
        }
        // The contract version belongs to the Kakao Alimtalk row alone. On any other channel it
        // is a field this client cannot account for.
        Optional<String> contract = Optional.empty();
        if (m.containsKey("alimtalk_contract_version")) {
            Results.protocol(channel.equals("alimtalk")
                && Json.string(m, "alimtalk_contract_version").equals("alimtalk-v1"));
            contract = Optional.of("alimtalk-v1");
        }
        return new MessageDetail(id, state, type, mode, mask, title, body, media,
            Results.timestamp(Json.string(m, "created_at")), channel, classification, group,
            contract);
    }

    // The read route answers the stored detail projection (contract MessageList_detail), checked
    // as the detail read checks it; a read is never a replay.
    static Models.Message storedMessage(Map<String,Object> m) {
        detail(m);
        Models.MessageStatus s = Results.status(m);
        return new Models.Message(s.messageId(), s.state(), false, s.resolvedType(), s.mode(),
            s.titleBytes(), s.bodyBytes(), s.mediaCount(), s.recipientMask());
    }
}
