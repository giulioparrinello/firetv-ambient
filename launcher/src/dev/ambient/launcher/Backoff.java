package dev.ambient.launcher;

import java.util.HashMap;
import java.util.Map;

/**
 * Waits as long as Spotify says after a 429 answer. No Android classes, so it can be tested on the PC.
 * A rate limit stops every request; a used-up quota only the endpoint that hit it, for as long as
 * Retry-After says (it can be hours).
 */
final class Backoff {
    static final long RATE_MS = 15_000;          // when Retry-After is missing
    static final long QUOTA_MS = 10 * 60_000;
    static final long MAX_MS = 24 * 3_600_000L;

    private final Map<String, Long> until = new HashMap<>();
    private long allUntil;

    /** Milliseconds still to wait before calling this endpoint, 0 if it can be called now. */
    synchronized long remaining(String endpoint, long now) {
        Long own = until.get(endpoint);
        return Math.max(0, Math.max(allUntil, own == null ? 0 : own) - now);
    }

    /** Records a 429. Returns the wait in milliseconds. */
    synchronized long hit(String endpoint, String retryAfter, String body, long now) {
        boolean quota = body != null && body.contains("QUOTA_EXCEEDED");
        long wait = seconds(retryAfter);
        if (wait < 0) wait = quota ? QUOTA_MS : RATE_MS;
        if (quota) until.put(endpoint, now + wait);
        else allUntil = Math.max(allUntil, now + wait);
        return wait;
    }

    private static long seconds(String s) {
        if (s == null) return -1;
        try {
            long n = Long.parseLong(s.trim());
            if (n < 0) return -1;
            // at least one second, and never past a day: then one request checks again
            return Math.min(MAX_MS, Math.max(1, Math.min(n, 86_400)) * 1000);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
