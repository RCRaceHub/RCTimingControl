package dev.monkeypatch.rctiming.domain.result;

/**
 * The one rule for when two cars share a place in a race (#1055): the same laps and the same time to the hundredth,
 * and a car that has crossed the line at all. It is used for the live order ({@code LiveRaceState}) and for the
 * stored result after corrections ({@link ResultCorrections}), so the live board and the final result can never
 * disagree about a dead heat. It only applies when the club has switched on shared places ({@code truncateToHundredths});
 * the caller checks that. Times are milliseconds, and a time of zero or less means the car has not crossed.
 *
 * <p>Other rankings in the code are different rules, not copies of this one: championship standings share a place on
 * points and countback, qualifying works from points or best times per its scoring method, and the lap-by-lap place
 * chart ({@code LapOrder}) orders by when each car crossed.
 */
public final class DeadHeat {

    private DeadHeat() {
    }

    /**
     * Whether a car shares the place of the one just ahead of it.
     *
     * @param lapsAhead laps completed by the car ahead
     * @param timeAheadMs the ranked time of the car ahead, in milliseconds
     * @param laps laps completed by this car
     * @param timeMs this car's ranked time, in milliseconds
     */
    public static boolean shares(int lapsAhead, long timeAheadMs, int laps, long timeMs) {
        return timeMs > 0 && lapsAhead == laps && timeAheadMs == timeMs;
    }
}
