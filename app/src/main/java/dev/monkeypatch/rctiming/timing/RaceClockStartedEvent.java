package dev.monkeypatch.rctiming.timing;

/**
 * The clock of a rolling-start race has started counting because its first car crossed the line (#1066). Published
 * by {@link RaceClockService#onFirstPassing} on the timing thread, only for a clock that was held; a clock that
 * starts with the start command has nothing to announce, as the command's own status event covers it. The announcer
 * sets its end-of-time timer from this, as the timer must follow the clock and not the start command.
 *
 * @param raceId the race
 */
public record RaceClockStartedEvent(long raceId) {}
