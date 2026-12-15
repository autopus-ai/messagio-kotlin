package dev.msgmcp;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import static dev.msgmcp.CrmIngestModels.Rejection;

/**
 * One ingest POST with the contract's retry rule. The ingest listener answers a 200
 * ingest_result or the nested {"error":{"code","message"}} envelope; only a code from the
 * contract's errors table is surfaced, and the message is dropped because it may echo request
 * content. A rejection index outside the request it answers is a protocol failure.
 */
final class CrmIngestTransport {
    // Package-private for CrmIngestContractTest, which holds both sets to the contract.
    static final Set<String> ERRORS = Set.of(("validation_failed invalid_json invalid_event_name invalid_event_id invalid_anonymous_id "
        + "invalid_user_id invalid_timestamp identity_missing properties_invalid properties_too_large traits_invalid trait_reserved consent_invalid "
        + "context_invalid context_too_large item_invalid too_old attribute_unregistered attribute_limit_reached event_name_blocked "
        + "event_name_limit_reached event_name_unregistered unauthorized identity_token_invalid forbidden origin_not_allowed app_id_not_allowed identity_token_required "
        + "consent_not_allowed consent_wording_required not_found method_not_allowed event_id_conflict crm_identity_conflict profile_erasing phone_unlink_denied_consent payload_too_large "
        + "batch_too_large unsupported_media_type rate_limited crm_quota_exceeded profile_cap_reached internal_error crm_unavailable").split(" "));
    static final Set<String> REJECTIONS = Set.of(("item_invalid invalid_event_id invalid_timestamp invalid_anonymous_id invalid_user_id "
        + "identity_missing invalid_event_name properties_invalid properties_too_large traits_invalid trait_reserved consent_invalid context_invalid "
        + "context_too_large identity_token_required consent_not_allowed consent_wording_required too_old event_id_conflict dropped_consent attribute_unregistered "
        + "attribute_limit_reached event_name_blocked event_name_limit_reached event_name_unregistered crm_identity_conflict profile_erasing "
        + "profile_cap_reached phone_unlink_denied_consent").split(" "));
    private static final long MAX_DELAY = 60_000;

    record Result(int accepted, int duplicate, List<Rejection> rejected) {}
    private record Answer(int status, Map<String, Object> body, long retryAfter) {}

    private final String base, key;
    private final Transport http;
    private final int maxRetries;
    private final CrmIngestApi.Sleeper sleeper;
    private final DoubleSupplier random;

    CrmIngestTransport(String base, String key, Transport http, int maxRetries, CrmIngestApi.Sleeper sleeper, DoubleSupplier random) {
        this.base = base; this.key = key; this.http = http; this.maxRetries = maxRetries; this.sleeper = sleeper; this.random = random;
    }

    /** The contract's schedule: min(60 s, 1 s * 2^attempt), equal jitter, at least Retry-After. */
    static long backoff(int attempt, double random, long retryAfter) {
        long delay = Math.min(MAX_DELAY, 1000L << Math.min(attempt, 16));
        long jittered = (long) (delay / 2.0 + random * delay / 2.0);
        return Math.min(MAX_DELAY, Math.max(jittered, retryAfter));
    }

    Result post(String path, Supplier<byte[]> body, int items) {
        for (int attempt = 0; ; attempt++) {
            Answer answer = send(path, body.get());
            if (answer.status() == 200) return result(answer.body(), items);
            // A single call's 429 profile_cap_reached is that item's rejection, not back-pressure:
            // only an operator raising the profile cap changes it, so a retry is refused again.
            boolean capReached = answer.status() == 429 && "profile_cap_reached".equals(code(answer.body()));
            boolean retryable = answer.status() == 0 || answer.status() == 429 && !capReached || answer.status() >= 500;
            if (!retryable || attempt >= maxRetries) {
                if (answer.status() == 0) throw new MsgmcpException(MsgmcpException.Kind.NETWORK);
                throw new MsgmcpException(MsgmcpException.Kind.HTTP, answer.status(), code(answer.body()));
            }
            sleeper.sleep(backoff(attempt, random.getAsDouble(), answer.retryAfter()));
        }
    }

    private Answer send(String path, byte[] body) {
        HttpResponse<byte[]> response;
        try { response = http.request(base + path, "POST", body, null, "application/json", 65536); }
        catch (MsgmcpException failure) {
            if (failure.kind() == MsgmcpException.Kind.NETWORK) return new Answer(0, null, 0);
            throw failure;
        }
        int status = response.statusCode();
        String header = response.headers().firstValue("retry-after").orElse("");
        long retryAfter = header.matches("[0-9]{1,6}") ? Long.parseLong(header) * 1000 : 0;
        try {
            if (!response.headers().firstValue("content-type").orElse("").equals("application/json")) throw MsgmcpException.protocol();
            String raw = Transport.decode(response.body());
            if (raw.contains(key)) throw MsgmcpException.protocol();
            return new Answer(status, Json.object(Json.parse(raw)), retryAfter);
        } catch (MsgmcpException failure) {
            // An intermediary's 429 or 5xx often carries an HTML page; it is still retryable.
            if (status == 429 || status >= 500) return new Answer(status, null, retryAfter);
            throw failure;
        }
    }

    private static String code(Map<String, Object> body) {
        if (body == null || body.size() != 1 || !(body.get("error") instanceof Map<?, ?> inner)) return null;
        if (inner.size() != 2 || !(inner.get("message") instanceof String) || !(inner.get("code") instanceof String code)) return null;
        return ERRORS.contains(code) ? code : null;
    }

    private static int count(Object value, int max) {
        if (!(value instanceof Long n) || n < 0 || n > max) throw MsgmcpException.protocol();
        return n.intValue();
    }

    static Result result(Map<String, Object> body, int items) {
        if (body.size() != 3 || !(body.get("rejected") instanceof List<?> rows) || rows.size() > items) throw MsgmcpException.protocol();
        int accepted = count(body.get("accepted"), items), duplicate = count(body.get("duplicate"), items);
        List<Rejection> rejected = new ArrayList<>();
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> m) || m.size() != 2 || !(m.get("code") instanceof String code) || !REJECTIONS.contains(code))
                throw MsgmcpException.protocol();
            rejected.add(new Rejection(count(m.get("index"), items - 1), code));
        }
        if (accepted + duplicate + rejected.size() > items) throw MsgmcpException.protocol();
        return new Result(accepted, duplicate, rejected);
    }
}
