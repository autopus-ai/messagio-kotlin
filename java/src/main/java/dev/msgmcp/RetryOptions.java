package dev.msgmcp;

import java.time.Duration;

/**
 * The retry settings of a client. {@code maxRetries} is how many times a call the contract marks
 * safe may be retried: 0-5, null for the default 2, and 0 is one attempt. {@code totalTimeout} is
 * the deadline of a retried call from its first attempt: above zero and at most 90 seconds, null
 * for the default 60 seconds. A value out of range refuses the call before it sends anything.
 */
public record RetryOptions(Integer maxRetries, Duration totalTimeout) {
    /** The defaults: two retries within 60 seconds. */
    public static final RetryOptions DEFAULT = new RetryOptions(null, null);
    /** One attempt per call. */
    public static final RetryOptions NONE = new RetryOptions(0, null);
}
