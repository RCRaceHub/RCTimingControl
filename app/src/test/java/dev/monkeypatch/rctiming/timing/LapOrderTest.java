package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.LapOrder.LapClock;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The lap history records who was where after each lap, by the order the cars crossed the line (position chart). */
class LapOrderTest {

    private static LiveTimingRowDto row(long entryId, int finalPosition, int laps, long lastPassing) {
        return new LiveTimingRowDto(entryId, "Driver " + entryId, String.valueOf(entryId), finalPosition, laps,
                lastPassing, null, null, null, null, 0, 0, null, null, null, true, 0L);
    }

    @Test
    void aCarThatPassedAnotherOnLapTwoIsFirstOnlyFromThen() {
        // Car 1 is quicker on lap 1 (10 s v 11 s), car 2 on lap 2 (9 s v 12 s): car 1 leads after lap 1, car 2 after lap 2
        long start = 1_000_000;
        List<LiveTimingRowDto> rows = List.of(
                row(2, 1, 2, start + 11_000 + 9_000),
                row(1, 2, 2, start + 10_000 + 12_000));
        Map<Long, LapClock> clocks = Map.of(
                1L, new LapClock(start + 22_000, List.of(10_000L, 12_000L)),
                2L, new LapClock(start + 20_000, List.of(11_000L, 9_000L)));

        assertThat(LapOrder.positionsAfterLap(1, rows, clocks)).containsEntry(1L, 1).containsEntry(2L, 2);
        assertThat(LapOrder.positionsAfterLap(2, rows, clocks)).containsEntry(2L, 1).containsEntry(1L, 2);
    }

    @Test
    void aCarThatHasNotCompletedTheLapIsNotPlacedForIt() {
        long start = 1_000_000;
        List<LiveTimingRowDto> rows = List.of(
                row(1, 1, 2, start + 20_000),
                row(2, 2, 1, start + 15_000));
        Map<Long, LapClock> clocks = Map.of(
                1L, new LapClock(start + 20_000, List.of(10_000L, 10_000L)),
                2L, new LapClock(start + 15_000, List.of(15_000L)));

        assertThat(LapOrder.positionsAfterLap(2, rows, clocks)).containsOnlyKeys(1L).containsEntry(1L, 1);
    }

    @Test
    void withoutUsableLapTimesEveryCarKeepsItsFinalPosition() {
        List<LiveTimingRowDto> rows = List.of(row(1, 1, 2, 5), row(2, 2, 2, 6));
        // Car 2's lap count was changed by a marshal adjustment: two laps counted but one lap time recorded
        Map<Long, LapClock> clocks = Map.of(
                1L, new LapClock(5, List.of(2L, 3L)),
                2L, new LapClock(6, List.of(6L)));

        assertThat(LapOrder.positionsAfterLap(1, rows, clocks)).containsEntry(1L, 1).containsEntry(2L, 2);
        assertThat(LapOrder.positionsAfterLap(1, rows, Map.of())).containsEntry(1L, 1).containsEntry(2L, 2);
    }

    @Test
    void placesListsEveryCarThatHasRunForEveryLapOfTheLeader() {
        List<LiveTimingRowDto> rows = List.of(row(1, 1, 2, 22_000), row(2, 2, 1, 15_000));

        // No live state: the places fall back to the final order and the lap times are unknown
        LapOrder order = LapOrder.of(rows, (LiveRaceState) null);

        assertThat(order.leaderLaps()).isEqualTo(2);
        assertThat(order.places()).containsExactly(
                new LapOrder.Place(1, 1, 1), new LapOrder.Place(1, 2, 2),
                new LapOrder.Place(2, 1, 1), new LapOrder.Place(2, 2, 2));
        assertThat(order.lapTimeMs(1, 1)).isNull();
    }

    @Test
    void copiedLapTimesGiveTheCrossingOrderWithoutTheLiveState() {
        long start = 1_000_000;
        List<LiveTimingRowDto> rows = List.of(
                row(2, 1, 2, start + 11_000 + 9_000),
                row(1, 2, 2, start + 10_000 + 12_000));

        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(10_000L, 12_000L), 2L, List.of(11_000L, 9_000L)));

        assertThat(order.places()).contains(
                new LapOrder.Place(1, 1, 1), new LapOrder.Place(1, 2, 2),
                new LapOrder.Place(2, 2, 1), new LapOrder.Place(2, 1, 2));
        assertThat(order.lapTimeMs(1, 2)).isEqualTo(12_000L);
    }

    @Test
    void placesOpenWithLapZeroFromTheGridNotTheFirstCrossing() {
        long start = 1_000_000;
        // Car 1 started second on the grid but crossed first, so lap 0 and lap 1 differ
        List<LiveTimingRowDto> rows = List.of(
                withStart(row(1, 1, 1, start + 10_000), 2),
                withStart(row(2, 2, 1, start + 11_000), 1),
                row(3, 3, 1, start + 12_000));

        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(10_000L), 2L, List.of(11_000L), 3L, List.of(12_000L)));

        assertThat(order.places()).startsWith(new LapOrder.Place(0, 2, 1), new LapOrder.Place(0, 1, 2))
                .contains(new LapOrder.Place(1, 1, 1), new LapOrder.Place(1, 2, 2))
                .doesNotContain(new LapOrder.Place(0, 3, 3));
        assertThat(order.places()).filteredOn(p -> p.lap() == 0).hasSize(2);
    }

    @Test
    void noLapZeroWhenTheCrossingOrderCannotBeWorkedOut() {
        // Two laps counted but one lap time recorded: every place falls back to the final one, so no grid step either
        List<LiveTimingRowDto> rows = List.of(withStart(row(1, 1, 2, 5), 2), withStart(row(2, 2, 2, 6), 1));

        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(2L, 3L), 2L, List.of(6L)));

        assertThat(order.startPlaces()).isEmpty();
        assertThat(order.places()).noneMatch(p -> p.lap() == 0);
    }

    private static LiveTimingRowDto withStart(LiveTimingRowDto r, int startPosition) {
        return new LiveTimingRowDto(r.entryId(), r.driverName(), r.carNumber(), r.position(), r.lapsCompleted(),
                r.lastPassingTimeMs(), null, null, null, null, 0, 0, null, null, null, true, 0L, startPosition);
    }

    @Test
    void inAStaggerCarsArePlacedByTheirOwnLapTimesNotWhenTheyCrossed() {
        // Car 1 left first and crossed first, but car 2 was quicker over its own laps
        List<LiveTimingRowDto> rows = List.of(row(2, 1, 2, 40_000), row(1, 2, 2, 20_000));
        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(10_000L, 12_000L), 2L, List.of(9_000L, 9_000L)), true);

        assertThat(order.placesAfterLap(2)).containsEntry(2L, 1).containsEntry(1L, 2);
    }

    @Test
    void aLeaderWhoStopsAndIsPassedStepsDownSoNoTwoCarsShareFirst() {
        long start = 1_000_000;
        // Car 1 leads lap 1 (10 s v 11 s) then stops; car 2 completes laps 2 and 3. Car 1 is a lap or more down.
        List<LiveTimingRowDto> rows = List.of(
                row(2, 1, 3, start + 11_000 + 11_000 + 11_000),
                row(1, 2, 1, start + 10_000));
        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(10_000L), 2L, List.of(11_000L, 11_000L, 11_000L)));

        assertThat(order.places()).contains(
                new LapOrder.Place(1, 1, 1), new LapOrder.Place(1, 2, 2),
                new LapOrder.Place(2, 2, 1), new LapOrder.Place(2, 1, 2),
                new LapOrder.Place(3, 2, 1), new LapOrder.Place(3, 1, 2));
        assertThat(order.places()).filteredOn(p -> p.lap() > 0).hasSize(6);
    }

    @Test
    void aLappedCarIsRankedBehindCarsOnTheLeadersLapEvenIfItCrossedMoreRecently() {
        long start = 1_000_000;
        // Car 3 is a lap down but its last crossing (lap 1, 21 s) is later than car 1's lap 1 (10 s); at the
        // moment car 1 completes lap 2 (20 s) it is behind car 2 (one lap done at 12 s) only if laps count first
        List<LiveTimingRowDto> rows = List.of(
                row(1, 1, 2, start + 20_000),
                row(2, 2, 2, start + 24_000),
                row(3, 3, 1, start + 21_000));
        LapOrder order = LapOrder.of(rows, Map.of(
                1L, List.of(10_000L, 10_000L), 2L, List.of(12_000L, 12_000L), 3L, List.of(21_000L)));

        assertThat(order.places()).filteredOn(p -> p.lap() == 2)
                .extracting(LapOrder.Place::entryId, LapOrder.Place::position)
                .containsExactlyInAnyOrder(tuple(1L, 1), tuple(2L, 2), tuple(3L, 3));
    }

    @Test
    void aCarWithNoLapsIsNotOnTheChart() {
        List<LiveTimingRowDto> rows = List.of(row(1, 1, 2, 20_000), row(2, 2, 0, 0));
        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(10_000L, 10_000L)));

        assertThat(order.places()).extracting(LapOrder.Place::entryId).containsOnly(1L);
    }

    @Test
    void whenTheCrossingOrderIsUnusableEveryCarKeepsItsCurrentPositionAtEveryLap() {
        // Car 2 has two laps counted but one lap time (a marshal adjustment)
        List<LiveTimingRowDto> rows = List.of(row(1, 1, 2, 5), row(2, 2, 2, 6));
        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(2L, 3L), 2L, List.of(6L)));

        assertThat(order.places()).containsExactly(
                new LapOrder.Place(1, 1, 1), new LapOrder.Place(1, 2, 2),
                new LapOrder.Place(2, 1, 1), new LapOrder.Place(2, 2, 2));
    }

    @Test
    void inAStaggerTheLiveChartRanksOnEachCarsOwnTime() {
        // Car 1 crossed first but car 2 was quicker over its own laps
        List<LiveTimingRowDto> rows = List.of(row(2, 1, 2, 40_000), row(1, 2, 2, 20_000));
        LapOrder order = LapOrder.of(rows, Map.of(1L, List.of(10_000L, 12_000L), 2L, List.of(9_000L, 9_000L)), true);

        assertThat(order.places()).filteredOn(p -> p.lap() == 2)
                .extracting(LapOrder.Place::entryId, LapOrder.Place::position)
                .containsExactlyInAnyOrder(tuple(2L, 1), tuple(1L, 2));
    }
}
