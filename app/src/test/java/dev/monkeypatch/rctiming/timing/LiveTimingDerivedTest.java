package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingDerivedDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LiveTimingDerivedTest {

    private static final long NOW = 1_000_000L;

    private static LiveTimingRowDto row(long id, int position, int laps, long lastPassing, Long lastLap, Long avg,
                                        int lapsDown, Long gapAhead, Integer start, boolean finished) {
        return new LiveTimingRowDto(id, "Driver " + id, String.valueOf(id), position, laps, lastPassing, lastLap, null,
                avg, null, lapsDown, lapsDown, null, gapAhead, null, finished, 0, start);
    }

    private static LiveTimingDerived.Context running(Long remaining) {
        return new LiveTimingDerived.Context(NOW, 0L, remaining, 1000, 1000);
    }

    private static LiveTimingDerivedDto derivedOf(LiveTimingRowDto r, LiveTimingDerived.Context ctx) {
        return LiveTimingDerived.apply(List.of(r), ctx).get(0).derived();
    }

    @Test
    void lapStateMovesFromUnderToAtToLateAgainstTheCarsAverage() {
        assertThat(derivedOf(row(1, 1, 5, NOW - 9_000, 10_000L, 10_000L, 0, null, null, false), running(null))
                .lapState()).isEqualTo("under");
        assertThat(derivedOf(row(1, 1, 5, NOW - 10_500, 10_000L, 10_000L, 0, null, null, false), running(null))
                .lapState()).isEqualTo("at");
        assertThat(derivedOf(row(1, 1, 5, NOW - 11_500, 10_000L, 10_000L, 0, null, null, false), running(null))
                .lapState()).isEqualTo("late");
    }

    @Test
    void paceIsOffOnceTheLapRunsLateOrTheLastLapWasSlowerThanAverage() {
        assertThat(derivedOf(row(1, 1, 5, NOW - 5_000, 9_000L, 10_000L, 0, null, null, false), running(null)).pace())
                .isEqualTo("on");
        assertThat(derivedOf(row(1, 1, 5, NOW - 5_000, 10_500L, 10_000L, 0, null, null, false), running(null)).pace())
                .isEqualTo("off");
        assertThat(derivedOf(row(1, 1, 5, NOW - 12_000, 9_000L, 10_000L, 0, null, null, false), running(null)).pace())
                .isEqualTo("off");
    }

    @Test
    void lapIsCountedFromTheResumeSoAStoppageIsNotHeldAgainstTheCar() {
        LiveTimingDerived.Context resumed = new LiveTimingDerived.Context(NOW, NOW - 2_000, null, 1000, 1000);
        LiveTimingDerivedDto derived = derivedOf(row(1, 1, 5, NOW - 60_000, 10_000L, 10_000L, 0, null, null, false),
                resumed);
        assertThat(derived.lapElapsedMs()).isEqualTo(2_000);
        assertThat(derived.lapState()).isEqualTo("under");
        assertThat(derived.signalLost()).isFalse();
    }

    @Test
    void signalIsLostAfterThreeAverageLapsAndAtLeastFifteenSeconds() {
        assertThat(derivedOf(row(1, 1, 5, NOW - 29_000, 9_000L, 10_000L, 0, null, null, false), running(null))
                .signalLost()).isFalse();
        assertThat(derivedOf(row(1, 1, 5, NOW - 31_000, 9_000L, 10_000L, 0, null, null, false), running(null))
                .signalLost()).isTrue();
        // A quick average lap still waits the 15 second floor
        assertThat(derivedOf(row(1, 1, 5, NOW - 14_000, 2_000L, 2_000L, 0, null, null, false), running(null))
                .signalLost()).isFalse();
        assertThat(derivedOf(row(1, 1, 5, NOW - 16_000, 2_000L, 2_000L, 0, null, null, false), running(null))
                .signalLost()).isTrue();
    }

    @Test
    void nothingTimeBasedIsSetWhileTheClockIsNotRunningOrAfterTheFlag() {
        LiveTimingDerived.Context stopped = new LiveTimingDerived.Context(NOW, null, null, 1000, 1000);
        LiveTimingDerivedDto whileStopped = derivedOf(row(1, 1, 5, NOW - 50_000, 9_000L, 10_000L, 0, null, null,
                false), stopped);
        assertThat(whileStopped.pace()).isNull();
        assertThat(whileStopped.signalLost()).isFalse();
        LiveTimingDerivedDto flagged = derivedOf(row(1, 1, 5, NOW - 50_000, 9_000L, 10_000L, 0, null, null, true),
                running(60_000L));
        assertThat(flagged.pace()).isNull();
        assertThat(flagged.predictedLaps()).isNull();
    }

    @Test
    void predictedLapsCountEveryCrossingInTheTimeLeftPlusTheOneAfter() {
        // 5 laps, 4 s into the lap, 30 s left, 10 s laps: (4 + 30) / 10 = 3, plus 1 for the flag lap
        LiveTimingDerivedDto derived = derivedOf(row(1, 1, 5, NOW - 4_000, 10_000L, 10_000L, 0, null, null, false),
                running(30_000L));
        assertThat(derived.predictedLaps()).isEqualTo(9);
        assertThat(derivedOf(row(1, 1, 5, NOW - 4_000, 10_000L, 10_000L, 0, null, null, false), running(0L))
                .predictedLaps()).isNull();
        assertThat(derivedOf(row(1, 1, 5, NOW - 4_000, 10_000L, 10_000L, 0, null, null, false), running(null))
                .predictedLaps()).isNull();
    }

    private static boolean closeFlag(LiveTimingRowDto r, long thresholdMs) {
        return LiveTimingDerived.apply(List.of(r), new LiveTimingDerived.Context(NOW, 0L, null, 1000, thresholdMs))
                .get(0).derived().close();
    }

    @Test
    void closeNeedsTheSameLapAFirstLapAndAGapWithinTheThreshold() {
        assertThat(closeFlag(row(2, 2, 5, NOW, 1L, 1L, 0, 800L, null, false), 1000)).isTrue();
        assertThat(closeFlag(row(2, 2, 5, NOW, 1L, 1L, 0, 1200L, null, false), 1000)).isFalse();
        assertThat(closeFlag(row(1, 1, 5, NOW, 1L, 1L, 0, 800L, null, false), 1000)).isFalse();
        assertThat(closeFlag(row(2, 2, 5, NOW, 1L, 1L, 1, 800L, null, false), 1000)).isFalse();
        assertThat(closeFlag(row(2, 2, 0, NOW, 1L, 1L, 0, 800L, null, false), 1000)).isFalse();
        assertThat(closeFlag(row(2, 2, 5, NOW, 1L, 1L, 0, 800L, null, false), 0)).isFalse();
    }

    @Test
    void placesGainedRanksTheGridPlaceAmongCarsThatHaveOneAndIsNullWithout() {
        List<LiveTimingRowDto> rows = List.of(
                row(1, 1, 5, NOW, 1L, 1L, 0, null, 3, false),
                row(2, 2, 5, NOW, 1L, 1L, 0, null, 1, false),
                row(3, 3, 5, NOW, 1L, 1L, 0, null, null, false));
        List<LiveTimingRowDto> out = LiveTimingDerived.apply(rows, running(null));
        // Car 1 started third, which is second among the two cars with a grid place; it runs first: gained 1
        assertThat(out.get(0).derived().placesGained()).isEqualTo(1);
        assertThat(out.get(1).derived().placesGained()).isEqualTo(-1);
        assertThat(out.get(2).derived().placesGained()).isNull();
    }

    @Test
    void lapsDownAreHeldAtZeroUntilEveryCarHasHadALapCounted() {
        List<LiveTimingRowDto> rows = List.of(
                row(1, 1, 2, NOW, 1L, 1L, 0, null, null, false),
                row(2, 2, 0, NOW, 1L, 1L, 2, null, null, false));
        assertThat(LiveTimingDerived.apply(rows, running(null))).allSatisfy(r -> {
            assertThat(r.lapsDown()).isZero();
            assertThat(r.intervalLapsDown()).isZero();
        });
        List<LiveTimingRowDto> allCrossed = List.of(
                row(1, 1, 3, NOW, 1L, 1L, 0, null, null, false),
                row(2, 2, 1, NOW, 1L, 1L, 2, null, null, false));
        assertThat(LiveTimingDerived.apply(allCrossed, running(null)).get(1).lapsDown()).isEqualTo(2);
    }
}
