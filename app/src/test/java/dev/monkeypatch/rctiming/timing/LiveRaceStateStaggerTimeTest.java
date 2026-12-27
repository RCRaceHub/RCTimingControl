package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** In a stagger start a car's total time, rank and gaps run from its own first counted crossing. */
class LiveRaceStateStaggerTimeTest {

    private static final long RACE = 1;
    private static final long START_MS = 1_000_000;

    private LiveRaceState state;

    @BeforeEach
    void setUp() {
        state = new LiveRaceState();
        state.putRaceStart(START_MS, false);
        // Car 1 leaves first, car 2 twenty seconds later
        state.putStartOffsets(Map.of(1L, 0L, 2L, 20_000L));
    }

    private void cross(long entryId, long secondsAfterStart) {
        long passingMs = START_MS + secondsAfterStart * 1000;
        state.applyLapPassing(new LapPassingEvent(RACE, "t" + entryId, passingMs * 1000), entryId, passingMs);
    }

    private LiveTimingRowDto row(long entryId) {
        return state.calculatePositions().stream().filter(r -> r.entryId() == entryId).findFirst().orElseThrow();
    }

    @Test
    void aCarsTotalTimeRunsFromItsOwnFirstCrossingNotTheRaceStart() {
        cross(1, 2);
        cross(1, 62);
        cross(2, 23);
        cross(2, 83);

        assertThat(row(1).totalTimeMs()).isEqualTo(60_000L);
        assertThat(row(2).totalTimeMs()).isEqualTo(60_000L);
    }

    @Test
    void aCarThatLeftLaterButWasQuickerOverItsOwnWindowRanksAhead() {
        cross(1, 2);
        cross(1, 62);
        cross(2, 23);
        cross(2, 80);

        assertThat(row(2).totalTimeMs()).isEqualTo(57_000L);
        assertThat(row(2).position()).isEqualTo(1);
        assertThat(row(1).position()).isEqualTo(2);
        assertThat(row(1).gapToLeaderMs()).isEqualTo(3_000L);
    }

    @Test
    void carsThatHaveOnlyStartedHaveNoGapBetweenThem() {
        cross(1, 2);
        cross(2, 23);

        assertThat(state.calculatePositions()).allSatisfy(r -> {
            assertThat(r.lapsCompleted()).isZero();
            assertThat(r.gapToLeaderMs()).isNull();
            assertThat(r.gapToAheadMs()).isNull();
        });
    }

    @Test
    void aPenaltyBeforeTheFirstLapMakesNoGap() {
        cross(1, 2);
        cross(2, 23);
        state.applyTimePenalty(1, 5_000);
        state.applyTimePenalty(2, 10_000);

        assertThat(state.calculatePositions()).allSatisfy(r -> {
            assertThat(r.gapToLeaderMs()).isNull();
            assertThat(r.gapToAheadMs()).isNull();
        });
    }

    @Test
    void aCarThatHasOnlyStartedShowsNoTotalTimeYet() {
        cross(2, 23);

        assertThat(row(2).totalTimeMs()).isNull();
    }

    @Test
    void aRaceWithNoStaggerStillTimesFromTheRaceStart() {
        LiveRaceState plain = new LiveRaceState();
        plain.putRaceStart(START_MS, false);
        plain.applyLapPassing(new LapPassingEvent(RACE, "t1", (START_MS + 2_000) * 1000), 1L, START_MS + 2_000);
        plain.applyLapPassing(new LapPassingEvent(RACE, "t1", (START_MS + 62_000) * 1000), 1L, START_MS + 62_000);

        assertThat(plain.calculatePositions().get(0).totalTimeMs()).isEqualTo(62_000L);
    }
}
