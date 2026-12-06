package dev.monkeypatch.rctiming.domain.round;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plans the heats of a heats-only competition where the drivers are shuffled each round so that everyone meets as
 * many different rivals as the heat size allows (Reedy Invitational, #953, idea #950). Round 1 is the same
 * championship-seeded snake draft every other generator uses; each later round is built greedily, putting every
 * driver in the heat where they would meet the fewest rivals they have already raced, then improved by swapping
 * pairs of drivers between heats while that lowers the repeat meetings.
 *
 * <p>The plan depends only on the driver order, the heat count and the round count, never on results, so every
 * round can be written when the run order is generated and the same input always gives the same heats. Heat sizes
 * stay as even as the driver count allows. Inside a heat the grid order rotates: a driver who started near the back
 * in earlier rounds starts nearer the front.
 *
 * <p>Pure: no Spring, no database. Called by the round generators on the request thread inside their transaction.
 */
public final class RotatingHeats {

    /** The most improvement passes over all pairs of drivers, so a large class cannot take unbounded time. */
    private static final int MAX_PASSES = 8;

    private RotatingHeats() {
    }

    /**
     * Plans every round of a class.
     *
     * @param drivers   the class's entry ids, best seed first; the order decides round 1
     * @param heatCount how many heats each round has, at least 1 and at most the number of drivers
     * @param rounds    how many rounds to plan, at least 1
     * @return for each round, its heats, each the entry ids in grid order (first is on pole)
     */
    public static List<List<List<Long>>> plan(List<Long> drivers, int heatCount, int rounds) {
        int heats = Math.max(1, Math.min(heatCount, Math.max(1, drivers.size())));
        return planFrom(snake(drivers, heats), rounds);
    }

    /**
     * Plans every round when round 1 is already settled, for instance after an official rearranged its heats on the
     * review screen. Later rounds keep round 1's heat sizes and meet the same fewest-repeats rule.
     *
     * @param firstRound round 1's heats, each the entry ids in grid order; the driver order for ties is the order of
     *                   the drivers read heat by heat
     * @param rounds     how many rounds to plan, at least 1
     * @return as {@link #plan}; round 1 is {@code firstRound} unchanged
     */
    public static List<List<List<Long>>> planFrom(List<List<Long>> firstRound, int rounds) {
        List<Long> drivers = firstRound.stream().flatMap(List::stream).toList();
        Map<Long, Map<Long, Integer>> met = new HashMap<>();
        Map<Long, Integer> slotSum = new HashMap<>();
        for (Long d : drivers) {
            met.put(d, new HashMap<>());
            slotSum.put(d, 0);
        }
        List<List<List<Long>>> plan = new ArrayList<>();
        for (int round = 0; round < rounds; round++) {
            List<List<Long>> composition = round == 0
                    ? firstRound
                    : shuffle(drivers, firstRound.stream().mapToInt(List::size).toArray(), met);
            List<List<Long>> gridded = new ArrayList<>();
            for (List<Long> heat : composition) {
                List<Long> ordered = new ArrayList<>(heat);
                // A driver whose earlier slots add up high started far back, so goes nearer the front now; the
                // input order breaks ties so the plan is the same every time
                ordered.sort(Comparator.<Long>comparingInt(slotSum::get).reversed()
                        .thenComparingInt(drivers::indexOf));
                if (round == 0) {
                    ordered = new ArrayList<>(heat);
                }
                for (int slot = 0; slot < ordered.size(); slot++) {
                    slotSum.merge(ordered.get(slot), slot, Integer::sum);
                }
                gridded.add(ordered);
                for (Long a : heat) {
                    for (Long b : heat) {
                        if (!a.equals(b)) {
                            met.get(a).merge(b, 1, Integer::sum);
                        }
                    }
                }
            }
            plan.add(gridded);
        }
        return plan;
    }

    /** The rivals a driver meets over the plan, counting each rival once. */
    public static int distinctRivals(List<List<List<Long>>> plan, Long driver) {
        return (int) plan.stream().flatMap(Collection::stream).filter(heat -> heat.contains(driver))
                .flatMap(Collection::stream).filter(other -> !other.equals(driver)).distinct().count();
    }

    private static List<List<Long>> snake(List<Long> drivers, int heats) {
        List<List<Long>> result = new ArrayList<>();
        for (int h = 0; h < heats; h++) {
            result.add(new ArrayList<>());
        }
        for (int i = 0; i < drivers.size(); i++) {
            result.get(RoundGeneratorService.snakeHeat(i, heats)).add(drivers.get(i));
        }
        return result;
    }

    /** One round built from the heat sizes of round 1, so every round has the same heats sizes as the snake draft. */
    private static List<List<Long>> shuffle(List<Long> drivers, int[] capacity, Map<Long, Map<Long, Integer>> met) {
        int heats = capacity.length;
        List<List<Long>> result = new ArrayList<>();
        for (int h = 0; h < heats; h++) {
            result.add(new ArrayList<>());
        }
        // Most-met drivers first: the ones with the fewest fresh rivals left are the hardest to place
        List<Long> order = new ArrayList<>(drivers);
        order.sort(Comparator.<Long>comparingInt(d -> met.get(d).size()).reversed()
                .thenComparingInt(drivers::indexOf));
        for (Long driver : order) {
            int best = -1;
            int bestCost = Integer.MAX_VALUE;
            for (int h = 0; h < heats; h++) {
                if (result.get(h).size() >= capacity[h]) {
                    continue;
                }
                int cost = costInHeat(driver, result.get(h), met);
                if (cost < bestCost) {
                    bestCost = cost;
                    best = h;
                }
            }
            result.get(best).add(driver);
        }
        improve(result, met);
        return result;
    }

    /** What a driver would add to the repeat meetings by joining a heat: the square of each rival's earlier meetings. */
    private static int costInHeat(Long driver, List<Long> heat, Map<Long, Map<Long, Integer>> met) {
        int cost = 0;
        for (Long other : heat) {
            int times = met.get(driver).getOrDefault(other, 0);
            cost += times * times * 2 + times;
        }
        return cost;
    }

    /** Swaps pairs of drivers between heats while a swap lowers the repeat meetings; stops when none does. */
    private static void improve(List<List<Long>> heats, Map<Long, Map<Long, Integer>> met) {
        for (int pass = 0; pass < MAX_PASSES; pass++) {
            boolean changed = false;
            for (int h1 = 0; h1 < heats.size(); h1++) {
                for (int h2 = h1 + 1; h2 < heats.size(); h2++) {
                    for (int i = 0; i < heats.get(h1).size(); i++) {
                        for (int j = 0; j < heats.get(h2).size(); j++) {
                            Long a = heats.get(h1).get(i);
                            Long b = heats.get(h2).get(j);
                            List<Long> restOfOne = without(heats.get(h1), a);
                            List<Long> restOfTwo = without(heats.get(h2), b);
                            int before = costInHeat(a, restOfOne, met) + costInHeat(b, restOfTwo, met);
                            int after = costInHeat(a, restOfTwo, met) + costInHeat(b, restOfOne, met);
                            if (after < before) {
                                heats.get(h1).set(i, b);
                                heats.get(h2).set(j, a);
                                changed = true;
                            }
                        }
                    }
                }
            }
            if (!changed) {
                return;
            }
        }
    }

    private static List<Long> without(List<Long> heat, Long driver) {
        List<Long> rest = new ArrayList<>(heat);
        rest.remove(driver);
        return rest;
    }
}
