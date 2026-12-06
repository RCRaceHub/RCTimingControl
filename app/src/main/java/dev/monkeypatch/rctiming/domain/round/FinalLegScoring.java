package dev.monkeypatch.rctiming.domain.round;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Scores a final run in legs, as the BRCA A final is (#427): in each leg a driver scores their finishing place
 * (1 for the winner, or 0 where the rules say so, as in ROAR), the best {@code legsCounted} legs are added and the
 * lowest total wins. A tie goes to the best single counting leg, then the second best, then the most laps over the counting legs, then the least time over
 * them. A driver who did not run a leg (no laps) scores one more than the number of drivers.
 *
 * <p>With {@code lastLegBreaksTies} (Reedy: "the higher finishing position in the second main determines the tie
 * breaker") a tie on points goes to the better place in the last leg run, before the countback above.
 *
 * <p>Pure: no Spring, no database. {@link FinalLegsService} and the championship standings read the legs' results
 * and call it.
 */
public final class FinalLegScoring {

    /** A leg's time for a driver is capped at this, so adding legs cannot overflow. */
    private static final long MAX_LEG_TIME_MS = 24L * 60 * 60 * 1000;

    private FinalLegScoring() {
    }

    /** One driver's run in one leg. */
    public record Run(int laps, long totalTimeMs) {
        public static final Run NONE = new Run(0, MAX_LEG_TIME_MS);
    }

    /** A driver's place in one leg or round of finals, with the run that earned it. */
    public record Placed(int place, Run run) {}

    /**
     * A driver's total over the counting legs.
     *
     * @param entryId  the driver's entry
     * @param points   the sum of the counting legs' points
     * @param laps     the laps over the counting legs
     * @param timeMs   the time over the counting legs, in milliseconds
     * @param legPoints the points in each leg, in leg order
     * @param counted  whether each leg counted towards the total, in leg order
     */
    public record Standing(long entryId, int points, int laps, long timeMs, List<Integer> legPoints, List<Boolean> counted) {}

    /**
     * Ranks the drivers over the legs that have been run.
     *
     * @param legs        each finished leg's runs by entry id, in leg order
     * @param drivers     everyone in the final, which includes anyone who did not run a leg
     * @param legsCounted how many legs count (0 for all of them); never more than the legs run so far
     * @return the drivers best first
     */
    public static List<Standing> rank(List<Map<Long, Run>> legs, Collection<Long> drivers, int legsCounted) {
        return rank(legs, drivers, legsCounted, false);
    }

    /**
     * As {@link #rank(List, Collection, int)}, with {@code winnerScoresZero} making a leg's winner score 0 and the
     * second place 2 (the ROAR triple A main) rather than 1 and 2.
     */
    public static List<Standing> rank(List<Map<Long, Run>> legs, Collection<Long> drivers, int legsCounted,
                                      boolean winnerScoresZero) {
        return rank(legs, drivers, legsCounted, winnerScoresZero, false);
    }

    /**
     * As {@link #rank(List, Collection, int, boolean)}, with {@code lastLegBreaksTies} sending a tie on points to the
     * driver who placed better in the last leg that has been run.
     */
    public static List<Standing> rank(List<Map<Long, Run>> legs, Collection<Long> drivers, int legsCounted,
                                      boolean winnerScoresZero, boolean lastLegBreaksTies) {
        List<Map<Long, Placed>> placed = new ArrayList<>();
        for (Map<Long, Run> leg : legs) {
            List<Map.Entry<Long, Run>> ran = leg.entrySet().stream()
                    .filter(e -> drivers.contains(e.getKey()) && e.getValue().laps() > 0)
                    .sorted(Comparator
                            .comparingInt((Map.Entry<Long, Run> e) -> e.getValue().laps()).reversed()
                            .thenComparingLong(e -> e.getValue().totalTimeMs())
                            .thenComparing(Map.Entry::getKey))
                    .toList();
            Map<Long, Placed> places = new HashMap<>();
            for (int i = 0; i < ran.size(); i++) {
                places.put(ran.get(i).getKey(), new Placed(i + 1, ran.get(i).getValue()));
            }
            placed.add(places);
        }
        return rankPlaced(placed, drivers, legsCounted, winnerScoresZero, lastLegBreaksTies);
    }

    /**
     * Ranks the drivers over legs, or rounds of finals (#865), whose places are already known.
     *
     * @param legs        each leg's places by entry id, in leg order; a driver missing from one did not run it
     * @param drivers     everyone to rank
     * @param legsCounted how many count (0 for all of them); never more than the legs given
     * @return the drivers best first
     */
    public static List<Standing> rankPlaced(List<Map<Long, Placed>> legs, Collection<Long> drivers,
                                            int legsCounted) {
        return rankPlaced(legs, drivers, legsCounted, false);
    }

    /** As {@link #rankPlaced(List, Collection, int)}, with the winner of a leg scoring 0 when {@code winnerScoresZero}. */
    public static List<Standing> rankPlaced(List<Map<Long, Placed>> legs, Collection<Long> drivers,
                                            int legsCounted, boolean winnerScoresZero) {
        return rankPlaced(legs, drivers, legsCounted, winnerScoresZero, false);
    }

    /**
     * As {@link #rankPlaced(List, Collection, int, boolean)}, with {@code lastLegBreaksTies} sending a tie on points
     * to the driver whose points in the last leg are lower (the better place), before the countback.
     */
    public static List<Standing> rankPlaced(List<Map<Long, Placed>> legs, Collection<Long> drivers,
                                            int legsCounted, boolean winnerScoresZero, boolean lastLegBreaksTies) {
        int didNotRun = drivers.size() + 1;
        List<Standing> standings = new ArrayList<>();
        for (Long driver : drivers) {
            List<Integer> points = new ArrayList<>();
            List<Run> runs = new ArrayList<>();
            for (Map<Long, Placed> leg : legs) {
                Placed placed = leg.get(driver);
                points.add(placed == null ? didNotRun : winnerScoresZero && placed.place() == 1 ? 0 : placed.place());
                runs.add(placed == null ? Run.NONE : placed.run());
            }
            standings.add(standing(driver, points, runs, legsCounted));
        }
        Comparator<Standing> byLastLeg = lastLegBreaksTies
                ? Comparator.comparingInt(FinalLegScoring::lastLegPoints)
                : (a, b) -> 0;
        standings.sort(Comparator.comparingInt(Standing::points)
                .thenComparing(byLastLeg)
                .thenComparing(FinalLegScoring::byCountingLegs)
                .thenComparing(Comparator.comparingInt(Standing::laps).reversed())
                .thenComparingLong(Standing::timeMs)
                .thenComparingLong(Standing::entryId));
        return standings;
    }

    private static Standing standing(long entryId, List<Integer> points, List<Run> runs, int legsCounted) {
        List<Integer> bestFirst = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            bestFirst.add(i);
        }
        bestFirst.sort(Comparator.<Integer>comparingInt(points::get)
                .thenComparing(Comparator.<Integer>comparingInt(i -> runs.get(i).laps()).reversed())
                .thenComparingLong(i -> runs.get(i).totalTimeMs()));
        int counting = legsCounted > 0 ? Math.min(legsCounted, points.size()) : points.size();
        boolean[] counted = new boolean[points.size()];
        int total = 0;
        int laps = 0;
        long time = 0;
        for (int k = 0; k < counting; k++) {
            int leg = bestFirst.get(k);
            counted[leg] = true;
            total += points.get(leg);
            laps += runs.get(leg).laps();
            time += Math.min(runs.get(leg).totalTimeMs(), MAX_LEG_TIME_MS);
        }
        List<Boolean> flags = new ArrayList<>();
        for (boolean c : counted) {
            flags.add(c);
        }
        return new Standing(entryId, total, laps, time, List.copyOf(points), flags);
    }

    /** A driver's points in the last leg run, or 0 when none has been run (so nobody is ordered by it). */
    private static int lastLegPoints(Standing standing) {
        List<Integer> points = standing.legPoints();
        return points.isEmpty() ? 0 : points.get(points.size() - 1);
    }

    /** The counting legs' points best first, compared one by one: 1 + 3 beats 2 + 2. */
    private static int byCountingLegs(Standing a, Standing b) {
        List<Integer> left = countingPoints(a);
        List<Integer> right = countingPoints(b);
        for (int i = 0; i < Math.min(left.size(), right.size()); i++) {
            int compared = Integer.compare(left.get(i), right.get(i));
            if (compared != 0) {
                return compared;
            }
        }
        return 0;
    }

    private static List<Integer> countingPoints(Standing standing) {
        List<Integer> counting = new ArrayList<>();
        for (int i = 0; i < standing.legPoints().size(); i++) {
            if (standing.counted().get(i)) {
                counting.add(standing.legPoints().get(i));
            }
        }
        counting.sort(Comparator.naturalOrder());
        return counting;
    }
}
