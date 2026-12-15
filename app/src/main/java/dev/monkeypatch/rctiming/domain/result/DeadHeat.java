package dev.monkeypatch.rctiming.domain.result;

/**
 * The rule for when two cars share a place in a race (#1055): the same laps and the same time, and a car that has
 * crossed the line at all. It is used for the live order ({@code LiveRaceState}) and for the stored result after
 * corrections ({@link ResultCorrections}), so the live board and the final result cannot disagree about a dead heat.
 * It only applies when the club has switched on shared places ({@code truncateToHundredths}); the caller checks that.
 * Times are milliseconds, whole hundredths when the club cuts times, and a time of zero or less means the car has not
 * crossed.
 *
 * <p>Other rankings are different rules, not copies of this one. Championship standings share a place on points and
 * countback, and the lap-by-lap place chart ({@code LapOrder}) orders by when each car crossed. Qualifying
 * ({@code QualifyingStandingsService.scoreRound}) has a similar test of its own, equal laps and equal time, but it is
 * switched by the scoring method's {@code splitTiedPlaces} and has no crossed-the-line guard, so cars that did not
 * run compare as tied; folding it in would change that, so it is left alone.
 */
public final class DeadHeat {

    private DeadHeat() {
    }

    /**
     * Whether a car shares the place of the one just ahead of it.
     *
     * @param lapsAhead   laps completed by the car ahead
     * @param timeAheadMs the ranked time of the car ahead, in milliseconds
     * @param laps        laps completed by this car
     * @param timeMs      this car's ranked time, in milliseconds
     */
    public static boolean shares(int lapsAhead, long timeAheadMs, int laps, long timeMs) {
        return timeMs > 0 && lapsAhead == laps && timeAheadMs == timeMs;
    }
}
