package dev.msgmcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static dev.msgmcp.MemberTemplateModels.*;
import static dev.msgmcp.MemberTemplateResults.*;

/**
 * ATM08: the automation unsubscribe event intake. It is a member write like the rest of the
 * automation family - the caller's own session and authority, the caller's Idempotency-Key, and
 * the producing system's event identity in the body. It is not the public token opt-out route,
 * which carries no registry row and is reached by a recipient's own link rather than a client.
 *
 * NOTHING IS RETRIED HERE. The event identity is the server's idempotency: a second delivery of
 * the same identity answers the rows the winning delivery wrote, and that answer is returned as
 * an {@link AutomationEventReplayed} rather than collapsed into a plain success. A caller that
 * wants to know whether this delivery did the work pattern-matches the outcome.
 *
 * This family lives in its own class because {@link MemberTemplateApi} is at its line ceiling;
 * it reaches the same automation routine prefix.
 */
public final class MemberAutomationEventApi {
    private final MemberRoutes routes;
    MemberAutomationEventApi(MemberRoutes routes) { this.routes = routes; }

    /**
     * Delivers one inbound unsubscribe event to the named routine. The feature key is the
     * declared catalog and is never defaulted; the event identity, the recipient and the moment
     * are all stated by the caller and are bounded here rather than trimmed.
     */
    public AutomationEventOutcome deliverAutomationUnsubscribeEvent(String featureKey,
            AutomationUnsubscribeEvent event, String idempotencyKey) {
        Inputs.visible(idempotencyKey, 128);
        MsgmcpException.require(FEATURE_KEYS.contains(featureKey) && event != null
            && event.eventId() != null && event.eventId().matches("[A-Za-z0-9_-]{1,128}")
            && Inputs.e164(event.recipient()) && event.occurredAt() != null);
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("event_id", event.eventId());
        body.put("recipient", event.recipient());
        body.put("occurred_at", Inputs.time(event.occurredAt()));
        String url = routes.v1("/automation-routines/" + featureKey + "/events");
        return outcome(routes.mutate(url, "POST", Json.write(body), idempotencyKey, 200),
            event.eventId());
    }

    /**
     * Projects the closed answer. The claim vocabulary is the contract's, so an excluded
     * recipient, a disabled routine and a foreign workspace stay three separate values.
     */
    private static AutomationEventOutcome outcome(Map<String,Object> m, String eventId) {
        fields(m, List.of("event_id", "claim", "replay"),
            List.of("settled", "notice_id"));
        String id = text(m, "event_id", 1, 128);
        Results.protocol(id.equals(eventId));
        String claim = member(m, "claim", EVENT_CLAIMS);
        String settled = m.containsKey("settled") ? member(m, "settled", EVENT_SETTLEMENTS) : null;
        String notice = m.containsKey("notice_id") ? text(m, "notice_id", 1, 128) : null;
        return flag(m, "replay")
            ? new AutomationEventReplayed(id, claim, settled, notice)
            : new AutomationEventDelivered(id, claim, settled, notice);
    }
}
