package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.format.JumpStartRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LiveRaceStateStaggerStartTest {

    private LiveRaceState state;

    @BeforeEach
    void setUp() {
        state = new LiveRaceState();
        state.putStartOffsets(Map.of(1L, 0L, 2L, 5_000L));
    }

    @Test
    void aCarCrossingAfterItsSlotStartsItsTimeAtTheCrossing() {
        assertThat(state.onStaggerCrossing(2, 20_000, null)).isTrue();

        assertThat(state.startOffsetMs(2)).isEqualTo(20_000);
        assertThat(state.lastStartOffsetMs()).isEqualTo(20_000);
    }

    @Test
    void aJumpStartDoesNotStartItsTimeAndTheNextCrossingDoes() {
        assertThat(state.onStaggerCrossing(2, 3_000, null)).isFalse();
        assertThat(state.startOffsetMs(2)).isEqualTo(5_000);
        assertThat(state.hasCrossedStart(2)).isFalse();

        assertThat(state.onStaggerCrossing(2, 70_000, null)).isTrue();
        assertThat(state.startOffsetMs(2)).isEqualTo(70_000);
    }

    @Test
    void aCrossingJustInsideTheGraceSettlesAtTheSlot() {
        assertThat(state.onStaggerCrossing(2, 4_900, null)).isFalse();

        assertThat(state.startOffsetMs(2)).isEqualTo(5_000);
        assertThat(state.hasCrossedStart(2)).isTrue();
    }

    @Test
    void onlyTheFirstCrossingSettlesTheStart() {
        state.onStaggerCrossing(2, 8_000, null);
        assertThat(state.onStaggerCrossing(2, 60_000, null)).isFalse();

        assertThat(state.startOffsetMs(2)).isEqualTo(8_000);
    }

    @Test
    void aLateStartIsLimitedToTheMostItMaySlip() {
        state.onStaggerCrossing(2, 200_000, 90_000L);

        assertThat(state.startOffsetMs(2)).isEqualTo(95_000);
    }

    @Test
    void anEntryWithNoSlotIsLeftAlone() {
        assertThat(state.onStaggerCrossing(9, 20_000, null)).isFalse();
    }

    @Test
    void underKeepSlotWindowAJumpStartedCarKeepsItsSlotAtTheNextCrossing() {
        state.putStaggerRules(JumpStartRule.KEEP_SLOT_WINDOW, 0);
        state.recordJumpStart(2, 2_000);

        assertThat(state.onStaggerCrossing(2, 3_000, null)).isFalse();
        assertThat(state.onStaggerCrossing(2, 70_000, null)).isFalse();

        assertThat(state.startOffsetMs(2)).isEqualTo(5_000);
        assertThat(state.hasCrossedStart(2)).isTrue();
    }

    @Test
    void underKeepSlotWindowALateCarThatDidNotJumpStillStartsAtItsCrossing() {
        state.putStaggerRules(JumpStartRule.KEEP_SLOT_WINDOW, 0);

        assertThat(state.onStaggerCrossing(2, 20_000, null)).isTrue();
        assertThat(state.startOffsetMs(2)).isEqualTo(20_000);
    }

    @Test
    void underCountAndPenaliseTheEarlyCrossingIsNotLeftOutAndSettlesTheStartAtTheSlot() {
        state.putStaggerRules(JumpStartRule.COUNT_AND_PENALISE, 0);

        assertThat(state.isBeforeSlot(2, 3_000)).isFalse();
        assertThat(state.onStaggerCrossing(2, 3_000, null)).isFalse();

        assertThat(state.hasCrossedStart(2)).isTrue();
        assertThat(state.startOffsetMs(2)).isEqualTo(5_000);
    }

    @Test
    void underTheDefaultRuleAnEarlyCrossingIsLeftOut() {
        assertThat(state.isBeforeSlot(2, 3_000)).isTrue();
    }

    @Test
    void theStartLineToLoopTimeMovesTheEdgeOfAJumpStart() {
        state.putStaggerRules(JumpStartRule.LOSE_EARLY_LAP, 1_500);

        // 5 s slot + 1.5 s to the loop, less the 250 ms grace: a crossing at 6.3 s is on time, one at 6.2 s is early
        assertThat(state.isBeforeSlot(2, 6_300)).isFalse();
        assertThat(state.isBeforeSlot(2, 6_200)).isTrue();
        assertThat(state.isBeforeSlot(2, 5_000)).isTrue();
        assertThat(state.earlyByMs(2, 5_000)).isEqualTo(1_500);
    }

    @Test
    void aCarCrossingWithinTheLoopTimeOfItsSlotIsOnTimeAndKeepsItsSlot() {
        state.putStaggerRules(JumpStartRule.LOSE_EARLY_LAP, 1_500);

        assertThat(state.onStaggerCrossing(2, 6_400, null)).isFalse();
        assertThat(state.startOffsetMs(2)).isEqualTo(5_000);
    }

    @Test
    void aLateCarStartsItsTimeAtTheLineNotTheLoop() {
        state.putStaggerRules(JumpStartRule.LOSE_EARLY_LAP, 1_500);

        assertThat(state.onStaggerCrossing(2, 21_500, null)).isTrue();
        assertThat(state.startOffsetMs(2)).isEqualTo(20_000);
    }

    @Test
    void windowEndsAreEachCarsStartPlusTheRaceLengthOnlyInAStagger() {
        assertThat(state.windowEndsMs(300_000L)).containsEntry(1L, 300_000L).containsEntry(2L, 305_000L);
        assertThat(state.windowEndsMs(null)).isEmpty();
        assertThat(new LiveRaceState().windowEndsMs(300_000L)).isEmpty();
    }
}
