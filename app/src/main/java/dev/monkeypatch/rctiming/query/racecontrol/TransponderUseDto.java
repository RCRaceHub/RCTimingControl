package dev.monkeypatch.rctiming.query.racecontrol;

/**
 * One earlier use of a transponder number, found by {@link TransponderHintQuery}: on an entry in any event, or as a
 * named driver in open practice.
 *
 * @param competitorId the competitor who used the number
 * @param driverName   the competitor's display name, or "Unknown" when the competitor row is missing
 * @param className    the racing class of the entry; null for practice or an entry with no class
 * @param eventName    the event of the entry, or the practice session's name
 * @param date         the event date, as {@code yyyy-MM-dd}; null for practice
 * @param practice     true when the use was a practice naming, false when it was an entry
 */
public record TransponderUseDto(long competitorId, String driverName, String className, String eventName,
                                String date, boolean practice) {}
