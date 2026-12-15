package dev.monkeypatch.rctiming.domain.race;

import java.util.Comparator;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/**
 * The one rule that puts the cars of a timed race in order: the most laps first, then the shortest total time, and
 * a car with no recorded time behind every car on its laps that has one. Whether two cars share a place is
 * {@code DeadHeat}'s rule.
 *
 * <p>Pure, with no Spring and no database. Live timing ({@code LiveRaceState}) and the corrected result
 * ({@code ResultCorrections}) both rank through it, so a race cannot be ordered one way on the screen and another
 * way on the result sheet (#1055). It is not used for qualifying points, championship standings or practice, which
 * rank by their own rules (points and countback, best lap).
 *
 * <p>Times are milliseconds; a time of zero or less means the car has no recorded time.
 */
public final class RaceOrder {

    private RaceOrder() {}

    /**
     * Orders items by laps (most first), then by time (shortest first, no time last). Equal items compare as
     * equal, so a stable sort keeps their earlier order; chain {@code thenComparing} for a further tie-break.
     *
     * @param laps the laps an item has completed
     * @param timeMs the time the item is ranked by (total time, with any time penalty added)
     */
    public static <T> Comparator<T> comparator(ToIntFunction<T> laps, ToLongFunction<T> timeMs) {
        return Comparator.comparingInt(laps).reversed()
                .thenComparingLong(item -> rankTime(timeMs.applyAsLong(item)));
    }

    /** A time to sort by: a car with no recorded time sorts after every real time. */
    private static long rankTime(long timeMs) {
        return timeMs > 0 ? timeMs : Long.MAX_VALUE;
    }
}
