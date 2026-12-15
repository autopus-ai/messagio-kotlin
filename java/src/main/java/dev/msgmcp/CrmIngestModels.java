package dev.msgmcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Items and answers of contracts/v1/crm-ingest.schema.json for a customer backend.
 *
 * An absent member is null. eventId and timestamp may be null: the client then mints a
 * lowercase UUIDv4 and the current instant, and returns the minted id so the same event can be
 * resent later and counted as a replay. Property, trait and context maps hold JSON values
 * (String, Number, Boolean, null, List and Map); the contract's limits are checked locally.
 */
public final class CrmIngestModels {
    private CrmIngestModels() {}

    /** One event or identity item; a batch may mix both. */
    public sealed interface Item permits Track, Identify {}

    public record Track(String event, String userId, String anonymousId, String eventId,
                        Instant timestamp, Map<String, ?> properties, Map<String, ?> context) implements Item {
        /** The common case: a named event for a known user, stamped now with a minted id. */
        public static Track of(String event, String userId) {
            return new Track(event, userId, null, null, null, null, null);
        }
        public Track withProperties(Map<String, ?> value) {
            return new Track(event, userId, anonymousId, eventId, timestamp, value, context);
        }
        public Track withEventId(String value) {
            return new Track(event, userId, anonymousId, value, timestamp, properties, context);
        }
    }

    public record Identify(String userId, String anonymousId, String eventId, Instant timestamp,
                           Map<String, ?> traits, Consent consent, Map<String, ?> context) implements Item {
        public static Identify of(String userId, Map<String, ?> traits) {
            return new Identify(userId, null, null, null, traits, null, null);
        }
        public Identify withConsent(Consent value) {
            return new Identify(userId, anonymousId, eventId, timestamp, traits, value, context);
        }
    }

    public enum ConsentValue { GRANTED, DENIED }

    /** A null member leaves that consent unchanged; at least one must be stated. */
    public record Consent(ConsentValue analytics, ConsentValue marketing) {}

    /**
     * A refused item. index points into the caller's own list. code is a contract rejection
     * code, or item_too_large for an item that could not fit in a request body and was never sent.
     * dropped_consent is not a failure: the profile denied analytics, the call still answered 200
     * and the item must not be retried.
     */
    public record Rejection(int index, String code) {}

    public record SingleResult(int accepted, int duplicate, List<Rejection> rejected, String eventId) {
        public SingleResult { rejected = List.copyOf(rejected); }
    }

    /**
     * A batch is cut into several requests that commit independently. unsent lists the caller
     * indexes never delivered because a request failed as a whole, and error is that failure;
     * both are empty and null when every request was answered.
     */
    public record BatchResult(int accepted, int duplicate, List<Rejection> rejected, List<String> eventIds,
                              List<Integer> unsent, MsgmcpException error) {
        public BatchResult {
            rejected = List.copyOf(rejected); eventIds = List.copyOf(eventIds); unsent = List.copyOf(unsent);
        }
    }
}
