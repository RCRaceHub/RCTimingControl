package dev.monkeypatch.rctiming.timing;

/**
 * A race crossing was ignored as sooner than the car's minimum lap (#1193). Published by {@code LapTimingService} on
 * the timing thread, for the audit log.
 *
 * @param raceId    the race in progress
 * @param entryId   the entry whose car crossed
 * @param sinceMs   milliseconds since its last counted crossing
 * @param minimumMs its minimum lap in milliseconds
 */
public record LapIgnoredEvent(long raceId, long entryId, long sinceMs, long minimumMs) {
}
