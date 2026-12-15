package dev.msgmcp;

import java.util.List;
import java.util.Map;
import static dev.msgmcp.AdvertisingModels.*;
import static dev.msgmcp.Models.*;

/** Projects the acceptance answers (R01): one message, or one masked status per recipient. */
final class SendResults {
    private SendResults() {}

    // A send answer adds the night reservation's scheduled state to the read states.
    private static final List<String> STATES = java.util.stream.Stream.concat(Inputs.STATES.stream(),
        java.util.stream.Stream.of("scheduled")).toList();

    private static MessageStatus accepted(Map<String,Object> m) { return Results.status(m, STATES); }

    static Message message(Map<String,Object> m) {
        Results.protocol(m.get("replayed") instanceof Boolean);
        MessageStatus s = accepted(m);
        Deferral deferral = AdvertisingResults.deferral(m);
        Results.protocol(deferral == null || s.state().equals("scheduled"));
        return new Message(s.messageId(), s.state(), (Boolean)m.get("replayed"), s.resolvedType(), s.mode(),
            s.titleBytes(), s.bodyBytes(), s.mediaCount(), s.recipientMask(), deferral, AdvertisingResults.warnings(m),
            AdvertisingResults.advertising(m), AdvertisingResults.price(m));
    }

    // A group answer is statuses only: it carries the one replay flag of the request and no
    // message identifier, because the request produced one message per recipient. A recipient
    // the advertising consent rules skip is excluded and carries only its mask.
    static MessageGroup group(Map<String,Object> m) {
        Results.protocol(m.get("replayed") instanceof Boolean && m.get("statuses") instanceof List<?>);
        List<?> raw = (List<?>)m.get("statuses");
        Results.protocol(!raw.isEmpty() && raw.size() <= 100);
        List<MessageStatus> statuses = raw.stream().map(Json::object)
            .map(one -> "excluded".equals(one.get("state")) ? excluded(one) : accepted(one)).toList();
        return new MessageGroup((Boolean)m.get("replayed"), statuses, AdvertisingResults.deferral(m),
            AdvertisingResults.warnings(m));
    }

    private static MessageStatus excluded(Map<String,Object> m) {
        String mask = Json.string(m, "recipient_mask");
        Results.protocol(m.size() == 2 && mask.matches("\\*{8}[0-9]{4}"));
        return new MessageStatus(null, "excluded", null, null, 0, 0, 0, mask);
    }
}
