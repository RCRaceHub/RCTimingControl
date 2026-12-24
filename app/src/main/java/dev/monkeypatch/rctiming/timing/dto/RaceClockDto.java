package dev.monkeypatch.rctiming.timing.dto;

/**
 * A race's clock, for the boards and the streaming overlay (#29).
 *
 * @param elapsedMs   race time so far, not counting time stopped
 * @param durationMs  the race's length from its format, or null when it has none
 * @param remainingMs time left, never below 0, or null without a length
 * @param running     whether the clock is counting now; a viewer counts on from {@code elapsedMs} while it is
 * @param staggerIntervalMs the time between one car's start and the next in grid order, 0 for a race that does not
 *                          start staggered; null where the clock does not say (only {@code GET .../clock} does, through
 *                          {@code RaceClockService.clockWithStart}).
 *                          Car {@code n} (from 0, in grid order) is due at {@code n * staggerIntervalMs} on the clock
 * @param startLineToLoopMs the time a car takes from the start line to the timing loop, which a crossing is
 *                          measured against; null as for {@code staggerIntervalMs}
 */
public record RaceClockDto(long raceId, String status, long elapsedMs, Long durationMs, Long remainingMs,
                           boolean running, Long staggerIntervalMs, Long startLineToLoopMs) {

    /** A clock that does not say how the race starts: the boards and the live feed, which have no use for it. */
    public RaceClockDto(long raceId, String status, long elapsedMs, Long durationMs, Long remainingMs,
                        boolean running) {
        this(raceId, status, elapsedMs, durationMs, remainingMs, running, null, null);
    }

    /** This clock with how the race starts, for a reader that follows a stagger start. */
    public RaceClockDto withStart(long staggerIntervalMs, long startLineToLoopMs) {
        return new RaceClockDto(raceId, status, elapsedMs, durationMs, remainingMs, running, staggerIntervalMs,
                startLineToLoopMs);
    }
}
