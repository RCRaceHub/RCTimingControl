package dev.monkeypatch.rctiming.query.championship;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The pure half of championship scoring: dropping the worst rounds under best X from Y, and ranking a class by
 * points and countback. Split out of {@link ChampionshipStandingsQuery} so the place projections
 * ({@link ChampionshipProjection}) score hypothetical places by exactly the rules the real standings use. No
 * database, no Spring, no state.
 */
public final class StandingsRanking {

    private StandingsRanking() {}

    /**
     * The rounds in round order, with every round past the driver's best X marked dropped. A driver with X rounds
     * or fewer keeps them all, so a round not raced costs nothing beyond the points it would have scored. Y does
     * not change the result; with no X every round counts. Best means most points, then the better (lower)
     * position, so a finish worth nothing is dropped before a DNS (position 0).
     */
    public static List<RoundResultDto> dropWorst(List<RoundResultDto> rounds, Integer bestX) {
        int count = rounds.size();
        int dropFrom = bestX != null ? Math.min(Math.max(0, bestX), count) : count;

        List<RoundResultDto> marked = new ArrayList<>(rounds);
        marked.sort(Comparator.comparingInt(RoundResultDto::points).reversed()
                .thenComparingInt(RoundResultDto::position));
        for (int i = dropFrom; i < count; i++) {
            RoundResultDto r = marked.get(i);
            marked.set(i, new RoundResultDto(r.roundNumber(), r.eventId(), r.eventName(), r.position(), r.points(),
                    r.excluded(), true));
        }
        marked.sort(Comparator.comparingInt(RoundResultDto::roundNumber));
        return marked;
    }

    /**
     * Each class (and each category split of it) by points, then by countback (see {@link #countbackCompare}),
     * then display name. Drivers level on
     * points and countback share a position and the next one skips ahead (1, 1, 3). Classes come out in racing class
     * order (a class with no racing class last): the order rows are first seen in follows hash-map order, which
     * changes with the ids.
     */
    public static List<StandingsRowDto> rank(List<StandingsRowDto> rows) {
        Map<Long, List<StandingsRowDto>> byClass = new LinkedHashMap<>();
        for (StandingsRowDto row : rows) {
            byClass.computeIfAbsent(row.racingClassId(), k -> new ArrayList<>()).add(row);
        }
        Map<Long, List<StandingsRowDto>> inClassOrder =
                new TreeMap<>(Comparator.nullsLast(Comparator.<Long>naturalOrder()));
        inClassOrder.putAll(byClass);

        List<StandingsRowDto> ranked = new ArrayList<>();
        for (List<StandingsRowDto> classRows : inClassOrder.values()) {
            classRows.sort(Comparator.comparingInt(StandingsRowDto::totalPoints).reversed()
                    .thenComparing(StandingsRanking::countbackCompare)
                    .thenComparing(StandingsRowDto::displayName));
            StandingsRowDto previous = null;
            int position = 0;
            for (int i = 0; i < classRows.size(); i++) {
                StandingsRowDto row = classRows.get(i);
                if (previous == null || row.totalPoints() != previous.totalPoints()
                        || countbackCompare(row, previous) != 0) {
                    position = i + 1;
                }
                ranked.add(new StandingsRowDto(row.driverId(), row.displayName(), row.racingClassId(),
                        row.totalPoints(), position, row.rounds(), row.category()));
                previous = row;
            }
        }
        return ranked;
    }

    /**
     * Countback between two drivers level on points: the one with more wins ahead, then more seconds, and so on
     * down the places. Only rounds that count are used (not dropped, not excluded, and raced), by the round's
     * position, so a dropped win does not help. Negative when {@code a} is ahead.
     */
    static int countbackCompare(StandingsRowDto a, StandingsRowDto b) {
        Map<Integer, Long> countA = countedPositions(a);
        Map<Integer, Long> countB = countedPositions(b);
        int last = Stream.concat(countA.keySet().stream(), countB.keySet().stream())
                .mapToInt(Integer::intValue).max().orElse(0);
        for (int place = 1; place <= last; place++) {
            int byPlace = Long.compare(countB.getOrDefault(place, 0L), countA.getOrDefault(place, 0L));
            if (byPlace != 0) {
                return byPlace;
            }
        }
        return 0;
    }

    /** How many counted rounds the row has at each position. */
    static Map<Integer, Long> countedPositions(StandingsRowDto row) {
        return row.rounds().stream()
                .filter(r -> !r.dropped() && !r.excluded() && r.position() > 0)
                .collect(Collectors.groupingBy(RoundResultDto::position, Collectors.counting()));
    }
}
