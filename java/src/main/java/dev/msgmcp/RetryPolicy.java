package dev.msgmcp;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * The retry rule of generated operations. The contract's x-msgmcp-retry on the
 * {@link ApiOperation} decides whether a call may repeat at all; nothing here looks at the method
 * or the key. Only 429, 5xx and network failures repeat, the key and the body bytes stay the ones
 * the first attempt sent, and maxRetries 0 is one attempt. Interrupting the calling thread during
 * a wait ends the call at once.
 */
public final class RetryPolicy {
    private static final int DEFAULT_MAX_RETRIES = 2;
    private static final Duration DEFAULT_TOTAL = Duration.ofSeconds(60);
    private static final Duration MAX_TOTAL = Duration.ofSeconds(90);
    /** A longer Retry-After is not waited out: the failure returns at once, with retryAfter. */
    private static final Duration MAX_RETRY_AFTER_WAIT = Duration.ofSeconds(30);
    private static final long BACKOFF_BASE_MS = 500;
    private static final long BACKOFF_CAP_MS = 8000;

    private RetryPolicy() {}

    /** The monotonic time, sleep and randomness the rule runs on. */
    public interface Clock {
        long nanoTime();
        void sleep(Duration wait) throws InterruptedException;
        double random();
    }

    static final Clock SYSTEM = new Clock() {
        @Override public long nanoTime() { return System.nanoTime(); }
        @Override public void sleep(Duration wait) throws InterruptedException { Thread.sleep(wait); }
        @Override public double random() { return ThreadLocalRandom.current().nextDouble(); }
    };

    /** Runs {@code attempt} until it answers or a failure is final, which then reports the attempts. */
    static Object drive(ApiOperation op, RetryOptions options, Duration timeout, Clock clock, Function<Duration, Object> attempt) {
        int wanted = options.maxRetries() == null ? DEFAULT_MAX_RETRIES : options.maxRetries();
        Duration total = options.totalTimeout() == null ? DEFAULT_TOTAL : options.totalTimeout();
        MsgmcpException.require(wanted >= 0 && wanted <= 5 && !total.isZero() && !total.isNegative() && total.compareTo(MAX_TOTAL) <= 0);
        int maxRetries = "safe".equals(op.retry()) || "keyed".equals(op.retry()) ? wanted : 0;
        long start = clock.nanoTime();
        MsgmcpException last = null;
        for (int attempts = 1; ; attempts++) {
            Duration remaining = total.minusNanos(clock.nanoTime() - start);
            Duration limit = maxRetries == 0 || timeout.compareTo(remaining) <= 0 ? timeout : remaining;
            // A deadline already passed starts no attempt: an exchange cannot take a non-positive timeout.
            if (limit.isZero() || limit.isNegative()) {
                throw last != null ? last : new MsgmcpException(MsgmcpException.Kind.NETWORK).withAttempts(attempts - 1);
            }
            try {
                return attempt.apply(limit);
            } catch (MsgmcpException failure) {
                last = failure;
                failure.withAttempts(attempts);
                if (attempts > maxRetries || !retryable(failure)) throw failure;
                Duration wait = wait(failure, attempts, clock);
                remaining = total.minusNanos(clock.nanoTime() - start);
                if (wait.compareTo(MAX_RETRY_AFTER_WAIT) > 0 || wait.compareTo(remaining) >= 0) throw failure;
                pause(clock, wait, attempts);
                Duration left = total.minusNanos(clock.nanoTime() - start);
                if (left.isZero() || left.isNegative()) throw failure;
            }
        }
    }

    private static Duration wait(MsgmcpException failure, int attempts, Clock clock) {
        long base = Math.min(BACKOFF_CAP_MS, BACKOFF_BASE_MS << (attempts - 1));
        double jitter = base / 2.0 + clock.random() * (base / 2.0);
        Duration backoff = Duration.ofNanos(Math.round(jitter * 1_000_000));
        Long after = failure.retryAfter();
        if (after == null) return backoff;
        Duration stated = Duration.ofSeconds(after);
        return stated.compareTo(backoff) > 0 ? stated : backoff;
    }

    private static void pause(Clock clock, Duration wait, int attempts) {
        try {
            clock.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MsgmcpException(MsgmcpException.Kind.ABORTED).withAttempts(attempts);
        }
    }

    private static boolean retryable(MsgmcpException failure) {
        return switch (failure.kind()) {
            case NETWORK -> true;
            case HTTP -> (failure.status() == 429 || failure.status() >= 500) && !failure.refusesRetry();
            default -> false;
        };
    }
}
