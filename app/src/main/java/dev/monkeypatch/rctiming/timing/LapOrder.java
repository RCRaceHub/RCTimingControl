package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.result.ResultSnapshotService;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who held which place at the end of each lap, worked out from the order the cars crossed the line. It serves the
 * stored lap history of a finished race ({@code ResultSnapshotService}) and the live position chart of a race on
 * track ({@code RaceBoardController}). The stored history lists only the laps each car completed ({@link #placesAfterLap});
 * the live chart ({@link #places()}) also keeps a stopped or lapped car on the chart, ranked behind the leader. It is a plain value built from copies of the
 * rows and lap times; it holds no lock and changes nothing. Times are milliseconds (UTC for passings).
 */
public final class LapOrder {

    /**
     * A car's lap times and the time of its last counted passing, which is all that is needed to work out when it
     * completed each lap.
     */
    public record LapClock(long lastPassingTimeMs, List<Long> lapTimes) {

        /** Time the car crossed the line to complete {@code lap} (1-based): its last passing minus the laps after it. */
        long completedLapAtMs(int lap) {
            long after = 0;
            for (int i = lap; i < lapTimes.size(); i++) {
                after += lapTimes.get(i);
            }
            return lastPassingTimeMs - after;
        }
    }

    /** One car's place at the end of one lap. */
    public record Place(int lap, long entryId, int position) {}

    private final List<LiveTimingRowDto> rows;
    private final Map<Long, LapClock> clocks;
    private final Map<Long, LapClock> orderClocks;
    private final boolean orderUsable;

    private LapOrder(List<LiveTimingRowDto> rows, Map<Long, LapClock> clocks) {
        this.rows = rows;
        this.clocks = clocks;
        // Decided once for the whole race, so one car's place never comes from a different rule than another's
        // within a lap, or between laps.
        this.orderUsable = rows.stream().allMatch(r -> r.lapsCompleted() == 0
                || (clocks.get(r.entryId()) != null && clocks.get(r.entryId()).lapTimes().size() == r.lapsCompleted()));
        this.orderClocks = this.orderUsable ? clocks : Map.of();
    }

    /**
     * Reads each car's lap times from the live state, one car at a time. That is not atomic with {@code rows}: for a
     * race still on track use {@link LiveRaceState#lapOrder()}, which copies both under the state's lock. For a
     * finished race, which no passing changes, this is safe. {@code state} may be null (a legacy snapshot, or no
     * live state), in which case every place falls back to the final position.
     *
     * @param rows  the final or current running order
     * @param state the race's live state, or null
     */
    public static LapOrder of(List<LiveTimingRowDto> rows, LiveRaceState state) {
        Map<Long, List<Long>> lapTimes = new HashMap<>();
        if (state != null) {
            for (LiveTimingRowDto row : rows) {
                lapTimes.put(row.entryId(), state.lapTimesSnapshot(row.entryId()));
            }
        }
        return of(rows, lapTimes, state != null && state.isStaggered());
    }

    /**
     * Builds the order from copied data, holding no lock. Where the crossing order can't be worked out (a lap count
     * changed by a marshal adjustment, for any car) every place falls back to the final position. A lapped car's
     * line ends where it stopped counting laps.
     *
     * @param rows     the running order
     * @param lapTimes each car's lap durations by entry id; a car missing or with none is treated as unknown
     */
    public static LapOrder of(List<LiveTimingRowDto> rows, Map<Long, List<Long>> lapTimes) {
        return of(rows, lapTimes, false);
    }

    /**
     * As {@link #of(List, Map)}. In a stagger start ({@code ownWindow}) each car is placed by the time it took to
     * complete each lap from its own first crossing, not by when it crossed the line, so the places agree with the
     * result, which ranks the same way.
     */
    public static LapOrder of(List<LiveTimingRowDto> rows, Map<Long, List<Long>> lapTimes, boolean ownWindow) {
        Map<Long, LapClock> clocks = new HashMap<>();
        for (LiveTimingRowDto row : rows) {
            List<Long> times = lapTimes.get(row.entryId());
            if (times != null && !times.isEmpty()) {
                // From its own first crossing a car's last passing is the sum of its laps
                long lastPassing = ownWindow ? times.stream().mapToLong(Long::longValue).sum() : row.lastPassingTimeMs();
                clocks.put(row.entryId(), new LapClock(lastPassing, times));
            }
        }
        return new LapOrder(rows, clocks);
    }

    /**
     * Lap 0 for a position chart: each car's place on the grid. The grid is used rather than the order of first
     * crossing because that order is not where cars started (a rolling or staggered start, a quick car lower down
     * the grid), and it is the same lap 0 for every car. A car without a grid position is left out, and so is every car when the crossing
     * order can't be worked out (every later place is then just the final position, and a grid-to-final step on
     * lap 1 would be a move that never happened). The values are grid numbers, which may skip (a car that has
     * not crossed yet is absent), while later places are ranks.
     */
    public List<Place> startPlaces() {
        if (!orderUsable) return List.of();
        return rows.stream()
                .filter(r -> r.startPosition() != null)
                .sorted(Comparator.comparingInt(LiveTimingRowDto::startPosition))
                .map(r -> new Place(0, r.entryId(), r.startPosition()))
                .toList();
    }

    /** Laps completed by the leading car; zero before anyone has completed one. */
    public int leaderLaps() {
        return rows.stream().mapToInt(LiveTimingRowDto::lapsCompleted).max().orElse(0);
    }

    /** The place of each car that completed {@code lap}; see {@link #positionsAfterLap}. */
    public Map<Long, Integer> placesAfterLap(int lap) {
        return positionsAfterLap(lap, rows, orderClocks);
    }

    /**
     * Every place held at the moment the leader completed each lap, lap by lap, for the live position chart. It
     * opens with lap 0, the grid order the cars set off from, so the chart shows who gained or lost places on the
     * first lap; a car with no grid position has no lap 0 point and its line starts at lap 1.
     *
     * <p>Every car that has completed a lap is ranked at every lap, as in a lap chart, so a car that stopped or was
     * lapped keeps a line that steps down as it is passed, and no two cars share a place at any lap. This differs
     * from {@link #placesAfterLap}, which places only the cars that completed that lap and is what the stored lap
     * history uses (there each entry is a counted lap, so no entry may be added for a lap a car did not complete).
     */
    public List<Place> places() {
        List<Place> places = new ArrayList<>(startPlaces());
        Map<Long, long[]> crossings = orderUsable ? crossingTimes() : Map.of();
        for (int lap = 1; lap <= leaderLaps(); lap++) {
            Map<Long, Integer> atLap = placesWhenLeaderCompleted(lap, crossings);
            for (LiveTimingRowDto row : rows) {
                Integer place = atLap.get(row.entryId());
                if (place != null) {
                    places.add(new Place(lap, row.entryId(), place));
                }
            }
        }
        return places;
    }

    /** When each car with laps crossed to complete each of them (index 0 is lap 1), built once per car in one pass. */
    private Map<Long, long[]> crossingTimes() {
        Map<Long, long[]> crossings = new HashMap<>();
        for (LiveTimingRowDto row : rows) {
            LapClock clock = orderClocks.get(row.entryId());
            if (row.lapsCompleted() > 0 && clock != null) {
                long[] times = new long[row.lapsCompleted()];
                long at = clock.lastPassingTimeMs();
                for (int i = times.length - 1; i >= 0; i--) {
                    times[i] = at;
                    at -= clock.lapTimes().get(i);
                }
                crossings.put(row.entryId(), times);
            }
        }
        return crossings;
    }

    /**
     * Ranks every car that has completed at least one lap at the moment the first car completed {@code lap}: by laps
     * completed by then (most first), then by when each crossed the line for its last of them, so a car a lap down
     * is behind however recently it passed. A car that had not completed a lap by then follows, in the order it
     * first does. When the crossing order can't be worked out every car holds its current position.
     */
    private Map<Long, Integer> placesWhenLeaderCompleted(int lap, Map<Long, long[]> crossings) {
        List<LiveTimingRowDto> cars = rows.stream().filter(r -> r.lapsCompleted() > 0).toList();
        Map<Long, Integer> places = new HashMap<>();
        if (!orderUsable) {
            cars.forEach(r -> places.put(r.entryId(), r.position()));
            return places;
        }
        // The leader's crossing of this lap: at least one car has completed it, as lap <= leaderLaps()
        long moment = cars.stream().filter(r -> r.lapsCompleted() >= lap)
                .mapToLong(r -> crossings.get(r.entryId())[lap - 1]).min().orElseThrow();
        Map<Long, Integer> lapsByMoment = new HashMap<>();
        Map<Long, Long> lastCrossing = new HashMap<>();
        for (LiveTimingRowDto car : cars) {
            long[] times = crossings.get(car.entryId());
            int laps = 0;
            while (laps < times.length && times[laps] <= moment) {
                laps++;
            }
            lapsByMoment.put(car.entryId(), laps);
            // A car with no lap yet is ordered by when it first crosses
            lastCrossing.put(car.entryId(), times[Math.max(laps, 1) - 1]);
        }
        List<LiveTimingRowDto> ranked = new ArrayList<>(cars);
        ranked.sort(Comparator
                .comparingInt((LiveTimingRowDto r) -> -lapsByMoment.get(r.entryId()))
                .thenComparingLong(r -> lastCrossing.get(r.entryId()))
                .thenComparingInt(LiveTimingRowDto::position));
        for (int i = 0; i < ranked.size(); i++) {
            places.put(ranked.get(i).entryId(), i + 1);
        }
        return places;
    }

    /**
     * The duration of a car's {@code lap} (1-based), or null when it isn't known. Unlike the places this doesn't need
     * the whole race's lap counts to agree, so it is given whenever the car has the time.
     */
    public Long lapTimeMs(long entryId, int lap) {
        LapClock clock = clocks.get(entryId);
        return clock != null && lap <= clock.lapTimes().size() ? clock.lapTimes().get(lap - 1) : null;
    }

    /**
     * The place of each car that completed {@code lap}, by the order they crossed the line to complete it: 1 is first
     * across. Cars that have not completed the lap are not placed. If any car that completed the lap has no usable
     * lap times (none recorded, or a count that differs from its laps because a marshal adjustment changed it)
     * the crossing order can't be trusted, so every car falls back to its final position.
     */
    static Map<Long, Integer> positionsAfterLap(int lap, List<LiveTimingRowDto> rows, Map<Long, LapClock> clocks) {
        List<LiveTimingRowDto> completed = rows.stream().filter(r -> r.lapsCompleted() >= lap).toList();
        boolean usable = completed.stream().allMatch(r -> {
            LapClock clock = clocks.get(r.entryId());
            return clock != null && clock.lapTimes().size() == r.lapsCompleted();
        });
        Map<Long, Integer> places = new HashMap<>();
        if (!usable) {
            completed.forEach(r -> places.put(r.entryId(), r.position()));
            return places;
        }
        List<LiveTimingRowDto> crossing = new ArrayList<>(completed);
        crossing.sort(Comparator
                .comparingLong((LiveTimingRowDto r) -> clocks.get(r.entryId()).completedLapAtMs(lap))
                .thenComparingInt(LiveTimingRowDto::position));
        for (int i = 0; i < crossing.size(); i++) {
            places.put(crossing.get(i).entryId(), i + 1);
        }
        return places;
    }
}
