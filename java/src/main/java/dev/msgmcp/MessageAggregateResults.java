package dev.msgmcp;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The bounded day or sender aggregate read. A day axis must cover its window in Korean
 * calendar order with no gap, a sender axis must carry unique keys inside the server's
 * bucket ceiling, and a bucket set that does not reconcile with its total is refused.
 */
final class MessageAggregateResults {
    private MessageAggregateResults() {}
    /** The server refuses a wider sender axis rather than truncating it. */
    private static final int MAX_BUCKETS = 200;
    /** Korean calendar days are a fixed nine-hour shift of the UTC instant. */
    private static final ZoneOffset SEOUL = ZoneOffset.ofHours(9);

    static Map<String,Object> aggregate(Map<String,Object> m, String dimension, Instant from, Instant to) {
        Results.protocol(dimension.equals(Json.string(m, "dimension")));
        Results.protocol(Results.timestamp(Json.string(m, "from")).equals(from)
            && Results.timestamp(Json.string(m, "to")).equals(to));
        Results.protocol(m.get("buckets") instanceof List<?>);
        List<?> rows = (List<?>) m.get("buckets");
        Results.protocol(rows.size() <= MAX_BUCKETS);
        List<String> keys = new ArrayList<>();
        long total = 0;
        try {
            for (Object value : rows) total = Math.addExact(total, bucket(Json.object(value), keys));
        } catch (ArithmeticException e) { throw MsgmcpException.protocol(); }
        Results.protocol(total == Json.number(m, "total"));
        if (dimension.equals("day")) {
            Results.protocol(keys.equals(dayKeys(from, to)));
        } else {
            Set<String> unique = new HashSet<>(keys);
            Results.protocol(unique.size() == keys.size());
        }
        return m;
    }

    private static long bucket(Map<String,Object> m, List<String> keys) {
        String key = Json.string(m, "key");
        Results.protocol(key.matches("[!-~]{1,128}"));
        keys.add(key);
        long sum = Results.counts(m.get("state_counts"));
        long declared = Json.number(m, "total");
        // A bucket whose states do not reconcile with its own total is refused, never coerced.
        Results.protocol(sum == declared);
        Results.channels(m.get("channels"), declared);
        return declared;
    }

    /** Every Korean calendar day the half-open window touches, in calendar order. */
    private static List<String> dayKeys(Instant from, Instant to) {
        LocalDate day = from.atOffset(SEOUL).toLocalDate();
        LocalDate last = to.minusNanos(1000).atOffset(SEOUL).toLocalDate();
        List<String> keys = new ArrayList<>();
        while (!day.isAfter(last)) {
            keys.add(day.toString());
            day = day.plusDays(1);
            Results.protocol(keys.size() <= MAX_BUCKETS);
        }
        return keys;
    }
}
