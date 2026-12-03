package dev.monkeypatch.rctiming.timing;

/**
 * A car has taken the flag in a race (#968): published by {@link LapTimingService} the first time a car's row is
 * finished, on the timing thread or a request thread, for the announcer's car-finish call.
 *
 * @param raceId  the race
 * @param entryId the entry that finished
 */
public record CarFinishedEvent(long raceId, long entryId) {}
