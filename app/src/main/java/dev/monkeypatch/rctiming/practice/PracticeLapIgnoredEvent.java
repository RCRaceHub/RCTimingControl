package dev.monkeypatch.rctiming.practice;

/**
 * An open practice crossing was ignored as sooner than the club's minimum lap (#1193). Published by
 * {@code PracticeTimingService} on the timing thread, for the audit log.
 *
 * @param driverName null for a car the session does not know
 * @param sinceMs    milliseconds since the car's last counted crossing
 * @param minimumMs  the club's minimum lap in milliseconds
 */
public record PracticeLapIgnoredEvent(long sessionId, Long eventId, String transponderNumber, String driverName,
                                      long sinceMs, long minimumMs) {
}
