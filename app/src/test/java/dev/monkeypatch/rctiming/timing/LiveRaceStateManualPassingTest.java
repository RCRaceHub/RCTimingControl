package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.LiveRaceState.ManualOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LiveRaceStateManualPassingTest {

    private LiveRaceState state;

    @BeforeEach
    void setUp() {
        state = new LiveRaceState();
        state.putRaceStart(100_000L, false);
        state.setManualDuplicateWindowMs(3_000L);
    }

    private void decoder(long entryId, long seconds) {
        state.applyLapPassing(new LapPassingEvent(1L, "T" + entryId, seconds * 1_000_000L), entryId);
    }

    private ManualOutcome tap(long entryId, long seconds) {
        return state.applyManualPassing(entryId, seconds * 1000L, seconds * 1000L, false).outcome();
    }

    @Test
    void aTapCountsALapAndMovesTheCarsLastPassing() {
        assertThat(tap(1L, 130)).isEqualTo(ManualOutcome.COUNTED);

        LiveRacePosition pos = state.positions.get(1L);
        assertThat(pos.getLapsCompleted()).isEqualTo(1);
        assertThat(pos.getLastPassingTimeMs()).isEqualTo(130_000L);
        // The first lap is timed from the race start
        assertThat(pos.getLapTimes()).containsExactly(30_000L);
    }

    @Test
    void aHandTimedLapIsLeftOutOfBestLastAndAverageLap() {
        decoder(1L, 100);
        decoder(1L, 130); // a decoder lap of 30 s
        tap(1L, 155);

        LiveRacePosition pos = state.positions.get(1L);
        assertThat(pos.getLapsCompleted()).isEqualTo(2);
        assertThat(pos.getBestLapMs()).isEqualTo(30_000L);
        assertThat(pos.getLastLapMs()).isEqualTo(30_000L);
        assertThat(pos.getAvgLapMs()).isEqualTo(30_000L);
        assertThat(pos.getLapTimes()).containsExactly(30_000L, 25_000L);
        assertThat(pos.getManualLapIndexes()).containsExactly(1);
    }

    @Test
    void aRowIsMarkedAsHandCountedOnlyWhileItsLatestLapWasCountedByHand() {
        decoder(1L, 100);
        decoder(1L, 130);
        assertThat(state.calculatePositions()).singleElement().satisfies(r -> assertThat(r.handLap()).isFalse());

        tap(1L, 155);
        assertThat(state.calculatePositions()).singleElement().satisfies(r -> assertThat(r.handLap()).isTrue());

        // The lap after a tap is timed from it, so it is a hand lap too; the one after that is the decoder's own
        decoder(1L, 185);
        assertThat(state.calculatePositions()).singleElement().satisfies(r -> assertThat(r.handLap()).isTrue());
        decoder(1L, 215);
        assertThat(state.calculatePositions()).singleElement().satisfies(r -> assertThat(r.handLap()).isFalse());
    }

    @Test
    void theLapAfterAHandTapCountsButIsNotUsedForBestOrAverage() {
        decoder(1L, 100);
        tap(1L, 120);
        decoder(1L, 150); // 30 s after the tap, which may be off by a second or two

        LiveRacePosition pos = state.positions.get(1L);
        assertThat(pos.getLapsCompleted()).isEqualTo(2);
        assertThat(pos.getBestLapMs()).isNull();
        assertThat(pos.getAvgLapMs()).isNull();
    }

    @Test
    void aTapJustAfterTheDecoderSawTheCarIsADuplicate() {
        decoder(1L, 100);
        decoder(1L, 130);

        assertThat(tap(1L, 132)).isEqualTo(ManualOutcome.DUPLICATE);
        assertThat(state.positions.get(1L).getLapsCompleted()).isEqualTo(1);
        // The window is the larger of the setting and 40% of the 30 s lap (12 s)
        assertThat(tap(1L, 143)).isEqualTo(ManualOutcome.COUNTED);
    }

    @Test
    void aSecondTapOnTheSameCarInTheWindowIsADuplicate() {
        assertThat(tap(1L, 130)).isEqualTo(ManualOutcome.COUNTED);
        assertThat(tap(1L, 131)).isEqualTo(ManualOutcome.DUPLICATE);
        assertThat(state.positions.get(1L).getLapsCompleted()).isEqualTo(1);
    }

    @Test
    void aDecoderPassingJustAfterATapIsTheSameCrossingAndAddsNoLap() {
        decoder(1L, 100);
        tap(1L, 130);
        decoder(1L, 131);

        LiveRacePosition pos = state.positions.get(1L);
        assertThat(pos.getLapsCompleted()).isEqualTo(1);
        assertThat(pos.getLastPassingTimeMs()).isEqualTo(131_000L);
        // The next lap runs from the decoder's time, so it is timed properly
        decoder(1L, 160);
        assertThat(pos.getBestLapMs()).isEqualTo(29_000L);
    }

    @Test
    void aTapStampedJustBeforeTheDecoderPassingIsStillADuplicate() {
        decoder(1L, 100);
        decoder(1L, 130);

        assertThat(state.applyManualPassing(1L, 129_850L, 129_850L, false).outcome()).isEqualTo(ManualOutcome.DUPLICATE);
    }

    @Test
    void aDecoderPassingStampedJustBeforeTheTapIsTheSameCrossing() {
        decoder(1L, 100);
        tap(1L, 130);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 129_900_000L), 1L);

        assertThat(state.positions.get(1L).getLapsCompleted()).isEqualTo(1);
    }

    @Test
    void undoOfATapThatIsNoLongerTheLatestIsRefused() {
        tap(1L, 130);
        long first = state.manualTaps().get(0).id();
        tap(2L, 140);

        assertThat(state.undoLastManual(first)).isEmpty();
        assertThat(state.undoLastManual(state.manualTaps().get(1).id())).isPresent();
    }

    @Test
    void aWindowOfZeroNeverDropsATap() {
        state.setManualDuplicateWindowMs(0);

        assertThat(tap(1L, 130)).isEqualTo(ManualOutcome.COUNTED);
        assertThat(tap(1L, 130)).isEqualTo(ManualOutcome.COUNTED);
    }

    @Test
    void aCarThatHasTakenTheFlagIsNotCounted() {
        state.applyManualPassing(1L, 130_000L, 130_000L, true);

        assertThat(tap(1L, 160)).isEqualTo(ManualOutcome.ALREADY_FLAGGED);
        assertThat(state.positions.get(1L).getLapsCompleted()).isEqualTo(1);
    }

    @Test
    void undoTakesBackTheLatestCountedTap() {
        tap(1L, 130);
        tap(1L, 160);

        assertThat(state.undoLastManual(null)).isPresent();

        LiveRacePosition pos = state.positions.get(1L);
        assertThat(pos.getLapsCompleted()).isEqualTo(1);
        assertThat(pos.getLastPassingTimeMs()).isEqualTo(130_000L);
        assertThat(pos.getLapTimes()).containsExactly(30_000L);
        assertThat(state.manualTaps().get(1).undone()).isTrue();
    }

    @Test
    void undoIsRefusedOnceTheCarHasMovedOn() {
        tap(1L, 130);
        decoder(1L, 160);

        assertThat(state.undoLastManual(null)).isEmpty();
    }

    @Test
    void undoUnflagsACarWhoseLastLapWasTheTap() {
        state.applyManualPassing(1L, 130_000L, 130_000L, true);

        assertThat(state.undoLastManual(null)).isPresent();
        assertThat(state.flagged).isEmpty();
        assertThat(state.firstFlaggedAtMs()).isEmpty();
    }

    @Test
    void handLapsPlaceCarsByLapsThenTime() {
        tap(1L, 130);
        tap(2L, 128);
        tap(2L, 160);

        assertThat(state.calculatePositions()).extracting(r -> r.entryId()).containsExactly(2L, 1L);
    }

    @Test
    void aTapMadeFourSecondsBeforeADecoderCrossingOnA13SecondLapIsAbsorbed() {
        decoder(1L, 100);
        decoder(1L, 113);
        decoder(1L, 126);
        decoder(1L, 139);
        assertThat(state.positions.get(1L).getLapsCompleted()).isEqualTo(3);

        // The tap is 4.3 s before the car's next crossing, outside the 3 s setting but inside 40% of a 13 s lap
        assertThat(state.applyManualPassing(1L, 148_700L, 148_700L, false).outcome()).isEqualTo(ManualOutcome.COUNTED);
        state.applyLapPassing(new LapPassingEvent(1L, "T1", 153_000_000L), 1L);

        LiveRacePosition pos = state.positions.get(1L);
        assertThat(pos.getLapsCompleted()).isEqualTo(4);
        assertThat(pos.getLastPassingTimeMs()).isEqualTo(153_000L);
    }
}
