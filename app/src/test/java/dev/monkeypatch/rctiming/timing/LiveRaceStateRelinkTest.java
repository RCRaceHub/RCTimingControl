package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Moving a linked transponder to another driver, or back to unknown, during a race (#1034). */
class LiveRaceStateRelinkTest {

    private LiveRaceState state;

    @BeforeEach
    void setUp() {
        state = new LiveRaceState();
        // Three crossings of an unknown number, linked to entry 1, then a car of its own for entry 3
        for (long s = 10; s <= 40; s += 10) {
            state.applyLapPassing(new LapPassingEvent(1L, "U1", s * 1_000_000L), null);
        }
        state.retroactiveLinkTransponder("U1", 1L);
        state.applyLapPassing(new LapPassingEvent(1L, "OWN3", 15_000_000L), 3L);
        state.applyLapPassing(new LapPassingEvent(1L, "OWN3", 35_000_000L), 3L);
    }

    private static LiveTimingRowDto row(List<LiveTimingRowDto> rows, long entryId) {
        return rows.stream().filter(r -> r.entryId() == entryId).findFirst().orElse(null);
    }

    @Test
    void movingALinkTakesTheLapsFromTheFirstDriverAndGivesThemToTheSecond() {
        assertThat(state.relinkRefusal("U1", 2L)).isNull();

        List<LiveTimingRowDto> rows = state.relinkTransponder("U1", 2L);

        assertThat(row(rows, 1L)).isNull();
        assertThat(row(rows, 2L).lapsCompleted()).isEqualTo(3);
        assertThat(row(rows, 3L).lapsCompleted()).isEqualTo(1);
        assertThat(state.getRuntimeLink("U1")).isEqualTo(2L);
        // Later crossings count for the new driver, and the old one is not credited again
        state.applyLapPassing(new LapPassingEvent(1L, "U1", 50_000_000L), state.getRuntimeLink("U1"));
        assertThat(row(state.calculatePositions(), 2L).lapsCompleted()).isEqualTo(4);
    }

    @Test
    void unlinkingPutsTheNumberBackToUnknownAndRemovesTheLaps() {
        List<LiveTimingRowDto> rows = state.relinkTransponder("U1", null);

        assertThat(row(rows, 1L)).isNull();
        assertThat(state.getRuntimeLink("U1")).isNull();
        assertThat(state.seenUnknownTransponders).contains("U1");
    }

    @Test
    void aNumberThatWasNeverLinkedIsRefused() {
        assertThat(state.relinkRefusal("NOPE", 2L)).contains("has not been linked");
    }

    @Test
    void movingToADriverWhoIsAlreadyBeingTimedIsRefused() {
        assertThat(state.relinkRefusal("U1", 3L)).contains("already being timed");
    }

    @Test
    void movingIsRefusedWhenTheDriverAlsoHasLapsFromAnotherNumber() {
        state.applyLapPassing(new LapPassingEvent(1L, "OTHER", 45_000_000L), 1L);

        assertThat(state.relinkRefusal("U1", 2L)).contains("more than one transponder");
    }

    @Test
    void movingToTheSameDriverIsRefused() {
        assertThat(state.relinkRefusal("U1", 1L)).contains("already linked");
    }

    @Test
    void swappingTwoDriversExchangesTheirLapsAndTheirNumbers() {
        // Entry 1 has 3 laps on U1 (linked); entry 3 has 1 lap on OWN3. They carried each other's cars
        assertThat(state.swapRefusal(1L, 3L)).isNull();

        List<LiveTimingRowDto> rows = state.swapTransponders(1L, 3L);

        assertThat(row(rows, 1L).lapsCompleted()).isEqualTo(1);
        assertThat(row(rows, 3L).lapsCompleted()).isEqualTo(3);
        assertThat(state.getRuntimeLink("U1")).isEqualTo(3L);
        assertThat(state.getRuntimeLink("OWN3")).isEqualTo(1L);
    }

    @Test
    void swapIsRefusedForADriverWhoHasNotCrossed() {
        assertThat(state.swapRefusal(1L, 9L)).contains("must have crossed");
    }

    @Test
    void swapIsRefusedWhenADriverHasLapsFromTwoNumbers() {
        state.applyLapPassing(new LapPassingEvent(1L, "OTHER", 45_000_000L), 1L);

        assertThat(state.swapRefusal(1L, 3L)).contains("more than one transponder");
    }

    @Test
    void swapIsRefusedForTheSameDriverTwice() {
        assertThat(state.swapRefusal(1L, 1L)).contains("two different");
    }

    @Test
    void movingAndSwappingAreRefusedForADriverWhoseLapsAMarshalAdjusted() {
        state.applyLapDelta(1L, 1);

        assertThat(state.relinkRefusal("U1", 2L)).contains("adjusted by a marshal");
        assertThat(state.swapRefusal(1L, 3L)).contains("adjusted by a marshal");
    }

    @Test
    void aJumpStartCrossingIsNotCountedWhenALinkIsMoved() {
        state.recordIgnoredPassing(new LapPassingEvent(1L, "U1", 5_000_000L), 1L);

        List<LiveTimingRowDto> rows = state.relinkTransponder("U1", 2L);

        assertThat(row(rows, 2L).lapsCompleted()).isEqualTo(3);
    }

    @Test
    void aRelinkThatIsNoLongerAllowedWhenItRunsChangesNothing() {
        // The driver took another number's laps after the caller checked
        state.applyLapPassing(new LapPassingEvent(1L, "OTHER", 45_000_000L), 1L);

        List<LiveTimingRowDto> rows = state.relinkTransponder("U1", 2L);

        assertThat(row(rows, 1L)).isNotNull();
        assertThat(row(rows, 2L)).isNull();
    }
}
