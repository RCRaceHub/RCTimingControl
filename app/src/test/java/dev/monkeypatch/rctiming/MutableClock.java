package dev.monkeypatch.rctiming;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * A UTC clock a test moves by hand, for code that takes an injected {@link Clock} (CLAUDE.md: time comes from a
 * {@code Clock}, so tests never sleep). The time is volatile, so a test thread can advance it while a publisher or
 * timer thread reads it.
 */
public final class MutableClock extends Clock {

    private volatile Instant now;

    /** A clock that starts at this instant. */
    public MutableClock(Instant start) {
        this.now = start;
    }

    /** Moves the clock forward by this much. */
    public void advance(Duration by) {
        now = now.plus(by);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return now;
    }
}
