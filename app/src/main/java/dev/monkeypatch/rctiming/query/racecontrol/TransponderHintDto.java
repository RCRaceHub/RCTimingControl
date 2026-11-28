package dev.monkeypatch.rctiming.query.racecontrol;

/**
 * One suggestion for who owns an unknown transponder, from
 * {@code GET /race-control/race/{raceId}/transponders/{number}/hints}.
 * A hint only suggests; nothing is credited until an official links the number.
 *
 * @param kind       why this driver is suggested
 * @param entryId    the driver's entry in this race, which the link dialog selects when the hint is tapped; null
 *                   when the driver is not in the race or is already being timed, so the hint is information only
 * @param driverName the driver's display name
 * @param carNumber  the car number in this race, or null
 * @param detail     one line for the referee, such as {@code Used it before: 4WD Buggy, Round 3 (2026-10-12)}
 */
public record TransponderHintDto(Kind kind, Long entryId, String driverName, String carNumber, String detail) {

    /** Where a hint comes from. */
    public enum Kind {
        /** The number was on this driver's entry in an earlier or the same event. */
        USED_BEFORE,
        /** The driver was named on this number in open practice. */
        PRACTICE,
        /** The driver is in this race and has not crossed the line yet, so the number may be theirs. */
        NOT_SEEN_YET
    }
}
