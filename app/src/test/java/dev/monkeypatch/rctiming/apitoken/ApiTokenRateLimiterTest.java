package dev.monkeypatch.rctiming.apitoken;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** A token gets its limit in each minute, counted on its own, and a new minute starts a new count. */
class ApiTokenRateLimiterTest {

    /** A clock the test moves. */
    private static final class Moving extends Clock {
        long ms = 1_000_000;

        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(ms); }
    }

    @Test
    void requestsBeyondTheLimitAreRefusedUntilTheNextMinute() {
        Moving clock = new Moving();
        ApiTokenRateLimiter limiter = new ApiTokenRateLimiter(2, clock);

        assertThat(limiter.acquire(1).allowed()).isTrue();
        ApiTokenRateLimiter.Decision second = limiter.acquire(1);
        assertThat(second.allowed()).isTrue();
        assertThat(second.remaining()).isZero();
        ApiTokenRateLimiter.Decision third = limiter.acquire(1);
        assertThat(third.allowed()).isFalse();
        assertThat(third.retryAfterSeconds()).isBetween(1L, 60L);

        clock.ms += 60_000;
        assertThat(limiter.acquire(1).allowed()).isTrue();
    }

    @Test
    void eachTokenIsCountedOnItsOwn() {
        ApiTokenRateLimiter limiter = new ApiTokenRateLimiter(1, new Moving());

        assertThat(limiter.acquire(1).allowed()).isTrue();
        assertThat(limiter.acquire(2).allowed()).isTrue();
        assertThat(limiter.acquire(1).allowed()).isFalse();
    }

    @Test
    void zeroMeansNoLimit() {
        ApiTokenRateLimiter limiter = new ApiTokenRateLimiter(0, new Moving());

        for (int i = 0; i < 1000; i++) {
            assertThat(limiter.acquire(1).allowed()).isTrue();
        }
    }
}
