package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Places a class's drivers across one set of finals: the A final's order, then the B final's without those who bumped
 * up into the A, and so on down the letters, so that the winner of the B final is placed after everyone in the A.
 * The championship standings and the combined result of finals run in rounds ({@link FinalsRoundsService}) both use
 * it. Pure: no Spring, no database.
 */
public final class FinalsPlacing {

    private FinalsPlacing() {
    }

    /**
     * One finished final.
     *
     * @param raceId      the race
     * @param finalLetter the final's letter; a final with none comes first
     * @param positions   its stored result rows
     * @param grid        the entries on its grid
     */
    public record Final(Long raceId, String finalLetter, List<ResultSnapshotDto.ResultRow> positions,
                        Set<Long> grid) {}

    /**
     * Each driver's place across the finals, by race id and then entry id. A final's own places are kept, so a lone
     * finisher's 4th stays 4th. A driver who raced two of the finals has the place from the higher one only, and one
     * who bumped up and then did not start it is classed last in the higher final.
     *
     * @param finals    the finals of one class that are placed together, in any order
     * @param openFinal the highest-lettered-first final still to be run, or null: finals below it are not placed,
     *                  since a driver may yet bump up out of them
     */
    public static Map<Long, Map<Long, Integer>> places(List<Final> finals, String openFinal) {
        List<Final> ordered = new ArrayList<>(finals);
        ordered.sort(Comparator.comparing(Final::finalLetter, Comparator.nullsFirst(Comparator.naturalOrder())));
        Map<Long, Map<Long, Integer>> overall = new HashMap<>();
        Set<Long> placed = new HashSet<>();
        Set<Long> onHigherGrid = new HashSet<>();
        int placesAbove = 0;
        for (int i = 0; i < ordered.size(); i++) {
            Final race = ordered.get(i);
            Map<Long, Integer> positions = new HashMap<>();
            overall.put(race.raceId(), positions);
            if (openFinal != null && race.finalLetter() != null && race.finalLetter().compareTo(openFinal) > 0) {
                continue; // a final above this one is still to run
            }
            List<ResultSnapshotDto.ResultRow> rows = new ArrayList<>(race.positions());
            rows.sort(Comparator.comparingInt(ResultSnapshotDto.ResultRow::position));
            int bumped = 0;
            for (ResultSnapshotDto.ResultRow row : rows) {
                if (onHigherGrid.contains(row.entryId()) || !placed.add(row.entryId())) {
                    bumped++; // placed in a final above, so not here
                    continue;
                }
                positions.put(row.entryId(), placesAbove + row.position() - bumped);
            }
            int lastPlace = Math.max(placesAbove,
                    positions.values().stream().mapToInt(Integer::intValue).max().orElse(0));
            // A driver bumped up who did not start this final is classed last in it, in the order they
            // finished the final below. Nobody is classed if no one raced this final.
            if (!rows.isEmpty()) {
                Set<Long> started = new HashSet<>();
                rows.forEach(row -> started.add(row.entryId()));
                Map<Long, Integer> belowPlace = new HashMap<>();
                for (Final lower : ordered.subList(i + 1, ordered.size())) {
                    lower.positions().forEach(row -> belowPlace.putIfAbsent(row.entryId(), row.position()));
                }
                List<Long> noStart = new ArrayList<>();
                for (Long entryId : race.grid()) {
                    if (!started.contains(entryId) && !onHigherGrid.contains(entryId)
                            && belowPlace.containsKey(entryId) && placed.add(entryId)) {
                        noStart.add(entryId);
                    }
                }
                noStart.sort((a, b) -> {
                    int byPlace = Integer.compare(belowPlace.get(a), belowPlace.get(b));
                    return byPlace != 0 ? byPlace : Long.compare(a, b);
                });
                for (Long entryId : noStart) {
                    positions.put(entryId, ++lastPlace);
                }
            }
            placesAbove = lastPlace;
            if (!rows.isEmpty()) {
                onHigherGrid.addAll(race.grid()); // a final nobody raced takes no one from the final below
            }
        }
        return overall;
    }
}
