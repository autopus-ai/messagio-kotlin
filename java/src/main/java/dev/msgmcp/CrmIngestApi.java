package dev.msgmcp;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import static dev.msgmcp.CrmIngestModels.*;

/**
 * Writes CRM track and identify events from a customer backend with a secret ingest key
 * (msk_ev_&lt;id&gt;.&lt;secret&gt;), per contracts/v1/crm-ingest.schema.json. The routes are
 * write-only: no call here reads a profile back. Items are checked locally in the contract's
 * precedence order, and a batch is cut into requests within the 500-item and 512 KB caps.
 *
 * Like the rest of this SDK it does not retry unless asked. Ingest is deduplicated by event_id,
 * so a caller may opt in to up to ten retries of 429, 5xx and network failures; a retry resends
 * the identical item and only sent_at changes.
 */
public final class CrmIngestApi {
    private static final Pattern SECRET_KEY = Pattern.compile("msk_ev_[0-9a-f]{32}\\.[A-Za-z0-9_-]{43}");
    private static final int SINGLE_MAX_BYTES = 32_768, BATCH_MAX_ITEMS = 500, BATCH_MAX_BYTES = 524_288;
    // A runaway caller list must not become an unbounded request loop.
    private static final int CALL_MAX_ITEMS = 10_000;
    private static final int ENVELOPE = CrmIngestValidation.bytes(Map.of("batch", List.of(), "sent_at", "0000-00-00T00:00:00.000Z"));

    /** The pause between attempts; the default blocks the calling thread and honours interruption. */
    interface Sleeper { void sleep(long milliseconds); }

    private final CrmIngestTransport transport;
    private final Supplier<Instant> clock;

    public CrmIngestApi(String origin, String secretKey) { this(origin, secretKey, 0); }

    public CrmIngestApi(String origin, String secretKey, int maxRetries) {
        this(origin, secretKey, maxRetries, CrmIngestApi::pause, Math::random, Instant::now);
    }

    CrmIngestApi(String origin, String secretKey, int maxRetries, Sleeper sleeper, DoubleSupplier random, Supplier<Instant> clock) {
        MsgmcpException.require(secretKey != null && SECRET_KEY.matcher(secretKey).matches());
        MsgmcpException.require(maxRetries >= 0 && maxRetries <= 10);
        this.transport = new CrmIngestTransport(Transport.origin(origin), secretKey, new Transport(secretKey), maxRetries, sleeper, random);
        this.clock = clock;
    }

    public SingleResult track(Track item) { return single("/v1/track", item); }

    public SingleResult identify(Identify item) { return single("/v1/identify", item); }

    /**
     * Sends every valid item in order. A request that fails as a whole stops delivery: the
     * remaining caller indexes are returned as unsent with that failure, and nothing already
     * committed is hidden. Resending the same items with the returned event ids is safe.
     */
    public BatchResult batch(List<? extends Item> items) {
        MsgmcpException.require(items != null && !items.isEmpty() && items.size() <= CALL_MAX_ITEMS);
        List<Map<String, Object>> prepared = new ArrayList<>();
        List<Rejection> rejected = new ArrayList<>();
        List<Integer> valid = new ArrayList<>(), sizes = new ArrayList<>();
        for (int index = 0; index < items.size(); index++) {
            Map<String, Object> item = map(items.get(index));
            prepared.add(item);
            String code = refusal(item);
            if (code != null) rejected.add(new Rejection(index, code));
            else { valid.add(index); sizes.add(CrmIngestValidation.bytes(item)); }
        }
        var split = CrmIngestValidation.split(sizes, BATCH_MAX_ITEMS, BATCH_MAX_BYTES, ENVELOPE);
        for (int position : split.oversize()) rejected.add(new Rejection(valid.get(position), "item_too_large"));
        int accepted = 0, duplicate = 0;
        List<Integer> unsent = new ArrayList<>();
        MsgmcpException error = null;
        for (List<Integer> positions : split.chunks()) {
            List<Integer> chunk = positions.stream().map(valid::get).toList();
            if (error != null) { unsent.addAll(chunk); continue; }
            List<Object> batch = chunk.stream().<Object>map(prepared::get).toList();
            try {
                var answer = transport.post("/v1/batch", () -> envelope(batch), chunk.size());
                accepted += answer.accepted(); duplicate += answer.duplicate();
                for (Rejection row : answer.rejected()) rejected.add(new Rejection(chunk.get(row.index()), row.code()));
            } catch (MsgmcpException failure) {
                error = failure; unsent.addAll(chunk);
            }
        }
        rejected.sort((left, right) -> Integer.compare(left.index(), right.index()));
        List<String> ids = prepared.stream().map(item -> String.valueOf(item.get("event_id"))).toList();
        return new BatchResult(accepted, duplicate, rejected, ids, unsent, error);
    }

    private SingleResult single(String path, Item input) {
        Map<String, Object> item = map(input);
        MsgmcpException.require(input != null);
        String code = refusal(item);
        if (code != null) throw new MsgmcpException(MsgmcpException.Kind.VALIDATION, 0, code);
        Supplier<byte[]> body = () -> {
            Map<String, Object> copy = new LinkedHashMap<>(item);
            copy.put("sent_at", now());
            return CrmIngestJson.write(copy).getBytes(StandardCharsets.UTF_8);
        };
        if (body.get().length > SINGLE_MAX_BYTES) throw new MsgmcpException(MsgmcpException.Kind.VALIDATION, 0, "item_too_large");
        var answer = transport.post(path, body, 1);
        return new SingleResult(answer.accepted(), answer.duplicate(), answer.rejected(), (String) item.get("event_id"));
    }

    private byte[] envelope(List<Object> batch) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("batch", batch); body.put("sent_at", now());
        return CrmIngestJson.write(body).getBytes(StandardCharsets.UTF_8);
    }

    private String refusal(Map<String, Object> item) {
        String code = CrmIngestValidation.validate(item, false, false);
        if (code != null) return code;
        String now = now();
        return CrmIngestValidation.adjustClock(now, now, (String) item.get("timestamp")).outcome().equals("too_old") ? "too_old" : null;
    }

    // map writes the wire item in the contract's member order, minting event_id and timestamp
    // when absent. A caller's malformed event id is kept so validation refuses it rather than
    // this client replacing the caller's dedup identity.
    private Map<String, Object> map(Item input) {
        Map<String, Object> item = new LinkedHashMap<>();
        if (input == null) return item;
        boolean track = input instanceof Track;
        Track t = track ? (Track) input : null;
        Identify i = track ? null : (Identify) input;
        item.put("type", track ? "track" : "identify");
        String id = track ? t.eventId() : i.eventId();
        item.put("event_id", id == null ? UUID.randomUUID().toString() : id);
        if (track) put(item, "event", t.event());
        put(item, "anonymous_id", track ? t.anonymousId() : i.anonymousId());
        put(item, "user_id", track ? t.userId() : i.userId());
        Instant stamp = track ? t.timestamp() : i.timestamp();
        item.put("timestamp", stamp == null ? now() : CrmIngestValidation.INSTANT.format(stamp.truncatedTo(ChronoUnit.MILLIS)));
        if (track) put(item, "properties", t.properties());
        else {
            put(item, "traits", i.traits());
            if (i.consent() != null) {
                Map<String, Object> consent = new LinkedHashMap<>();
                if (i.consent().analytics() != null) consent.put("analytics", i.consent().analytics().name());
                if (i.consent().marketing() != null) consent.put("marketing", i.consent().marketing().name());
                item.put("consent", consent);
            }
        }
        put(item, "context", track ? t.context() : i.context());
        return item;
    }

    private static void put(Map<String, Object> item, String key, Object value) { if (value != null) item.put(key, value); }

    private String now() { return CrmIngestValidation.INSTANT.format(clock.get()); }

    private static void pause(long milliseconds) {
        try { Thread.sleep(milliseconds); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new MsgmcpException(MsgmcpException.Kind.ABORTED); }
    }

}
