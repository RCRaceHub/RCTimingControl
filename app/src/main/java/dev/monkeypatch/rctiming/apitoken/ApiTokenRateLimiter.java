package dev.monkeypatch.rctiming.apitoken;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits how many requests one API token may make in a minute (#750), so a runaway or careless tool cannot starve the
 * timing screens that share the server. A fixed one-minute window per token, counted in memory: a restart forgets the
 * counts, which only ever lets a tool through, and nothing is stored. Called from {@code ExtTokenFilter} on the request
 * thread of every request a valid token makes; safe for many threads at once.
 */
public class ApiTokenRateLimiter {

    private static final long WINDOW_MS = 60_000;

    private final int limitPerMinute;
    private final Clock clock;
    private final ConcurrentHashMap<Long, Window> windows = new ConcurrentHashMap<>();

    /**
     * @param limitPerMinute requests a token may make in each minute; 0 or less means no limit
     * @param clock          the time source, a fixed one in tests
     */
    public ApiTokenRateLimiter(int limitPerMinute, Clock clock) {
        this.limitPerMinute = limitPerMinute;
        this.clock = clock;
    }

    /**
     * What a request found: whether it may go ahead, the limit, how many requests are left in the window and how many
     * seconds until the window resets.
     */
    public record Decision(boolean allowed, int limit, int remaining, long retryAfterSeconds) {
    }

    /** Counts one request by the token and says whether it is within the limit. */
    public Decision acquire(long tokenId) {
        if (limitPerMinute <= 0) {
            return new Decision(true, 0, 0, 0);
        }
        long now = clock.millis();
        if (windows.size() > 10_000) {
            windows.values().removeIf(w -> now - w.start >= WINDOW_MS);
        }
        Window window = windows.compute(tokenId, (id, old) -> {
            if (old == null || now - old.start >= WINDOW_MS) {
                return new Window(now, 1);
            }
            return new Window(old.start, old.count + 1);
        });
        long retry = Math.max(1, (window.start + WINDOW_MS - now + 999) / 1000);
        int remaining = Math.max(0, limitPerMinute - window.count);
        return new Decision(window.count <= limitPerMinute, limitPerMinute, remaining, retry);
    }

    private record Window(long start, int count) {
    }
}
