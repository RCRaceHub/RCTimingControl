package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LiveRaceStateRetroactiveTest {

    private LiveRaceState state;

    @BeforeEach
    void setUp() {
        state = new LiveRaceState();
    }

    @Test
    void retroactiveLinkCreditsAllPassingsForTransponder() {
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-1", 1_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-1", 2_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-1", 3_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "OTHER", 1_500_000L), 999L);

        List<LiveTimingRowDto> positions = state.retroactiveLinkTransponder("UNKNOWN-1", 100L);

        LiveTimingRowDto entry100 = positions.stream()
                .filter(p -> p.entryId() == 100L)
                .findFirst()
                .orElseThrow();
        assertThat(entry100.lapsCompleted()).isEqualTo(2);
    }

    @Test
    void retroactiveLinkRemovesTransponderFromUnknownSet() {
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-2", 1_000_000L), null);
        assertThat(state.seenUnknownTransponders).contains("UNKNOWN-2");

        state.retroactiveLinkTransponder("UNKNOWN-2", 200L);

        assertThat(state.seenUnknownTransponders).doesNotContain("UNKNOWN-2");
    }

    @Test
    void retroactiveLinkReturnsRecalculatedPositions() {
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 1_000_000L), 1L);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 2_000_000L), 1L);
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-3", 1_100_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-3", 2_100_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-3", 3_100_000L), null);

        List<LiveTimingRowDto> positions = state.retroactiveLinkTransponder("UNKNOWN-3", 2L);

        assertThat(positions).hasSize(2);
        assertThat(positions.get(0).entryId()).isEqualTo(2L);
        assertThat(positions.get(0).position()).isEqualTo(1);
    }

    @Test
    void retroactiveLinkOnEmptyHistoryIsNoop() {
        List<LiveTimingRowDto> positions = state.retroactiveLinkTransponder("NONEXISTENT", 300L);
        assertThat(positions).isEmpty();
    }

    @Test
    void retroactiveLinkPreservesLapHistoryOrder() {
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 1_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 3_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 5_000_000L), null);

        int initialHistorySize = state.lapHistory.size();
        state.retroactiveLinkTransponder("T1", 1L);

        assertThat(state.lapHistory).hasSize(initialHistorySize);
    }

    @Test
    void countPassingsForTransponderReturnsCorrectCount() {
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 1_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 2_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "T2", 1_500_000L), null);

        assertThat(state.countPassingsForTransponder("T1")).isEqualTo(2);
        assertThat(state.countPassingsForTransponder("T2")).isEqualTo(1);
        assertThat(state.countPassingsForTransponder("NONEXISTENT")).isZero();
    }

    @Test
    void positionsCarryTheEntrysCarNumberOrNullWhenNoneIsRecorded() {
        state.putEntryCarNumber(1L, "7");
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 1_000_000L), 1L);
        state.applyLapPassing(new LapPassingEvent(1L, "T2", 1_100_000L), 2L);

        List<LiveTimingRowDto> positions = state.calculatePositions();

        assertThat(positions).extracting(LiveTimingRowDto::carNumber).containsExactly("7", null);
    }

    @Test
    void positionsCarryTheEntrysGridPositionOrNullWhenItHadNone() {
        state.putEntryStartPosition(1L, 3);
        state.putEntryStartPosition(2L, null);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 1_000_000L), 1L);
        state.applyLapPassing(new LapPassingEvent(1L, "T2", 1_100_000L), 2L);

        List<LiveTimingRowDto> positions = state.calculatePositions();

        assertThat(positions).extracting(LiveTimingRowDto::startPosition).containsExactly(3, null);
    }

    @Test
    void retroactiveLinkMadeAfterTheTimeIsUpStopsTheCarAtItsFlag() {
        state.putRaceStart(1_000L, false);
        for (long ms = 2_000L; ms <= 10_000L; ms += 2_000L) {
            state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-9", ms * 1000L), null);
        }

        // a 5 s race that started at 1 s ends at 6 s: the passing at 6 s counts and is the last
        List<LiveTimingRowDto> positions = state.retroactiveLinkTransponder("UNKNOWN-9", 9L, new LiveRaceState.ReplayRules(5_000L, null, null));

        LiveTimingRowDto row = positions.stream().filter(p -> p.entryId() == 9L).findFirst().orElseThrow();
        assertThat(row.lapsCompleted()).isEqualTo(2);
        assertThat(row.finished()).isTrue();
    }

    @Test
    void retroactiveLinkInARaceOfSetLapsStopsAtTheTarget() {
        for (long ms = 2_000L; ms <= 10_000L; ms += 2_000L) {
            state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-8", ms * 1000L), null);
        }

        List<LiveTimingRowDto> positions = state.retroactiveLinkTransponder("UNKNOWN-8", 8L, new LiveRaceState.ReplayRules(null, 3, null));

        assertThat(positions.stream().filter(p -> p.entryId() == 8L).findFirst().orElseThrow().lapsCompleted())
                .isEqualTo(3);
    }

    @Test
    void retroactiveLinkInARollingStartCountsTheTimeFromTheFirstCrossing() {
        state.putRaceStart(1_000L, true);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 3_000_000L), 1L);
        for (long ms = 4_000L; ms <= 10_000L; ms += 2_000L) {
            state.applyLapPassing(new LapPassingEvent(1L, "UNKNOWN-7", ms * 1000L), null);
        }

        // the clock began at 3 s, so a 5 s race ends at 8 s and not at 6 s
        List<LiveTimingRowDto> positions = state.retroactiveLinkTransponder("UNKNOWN-7", 7L,
                new LiveRaceState.ReplayRules(5_000L, null, null));

        assertThat(positions.stream().filter(p -> p.entryId() == 7L).findFirst().orElseThrow().lapsCompleted())
                .isEqualTo(2);
    }
}
