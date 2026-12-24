package dev.monkeypatch.rctiming.simulator;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class HeatTrackerTest {

    private static HeatTracker.Heat heat(long raceId, String status) {
        return new HeatTracker.Heat(raceId, status, List.of(List.of("1001", "2001"), List.of("1002"), List.of("1003")));
    }

    private static HeatTracker tracker() {
        return new HeatTracker(12_000, new Random(9));
    }

    @Test
    void nothingIsSentWhenNoHeatIsOnTheTrack() {
        HeatTracker t = tracker();
        t.update(null, 0);
        assertThat(t.drain(60_000)).isEmpty();
        assertThat(t.raceId()).isEqualTo(-1);
    }

    @Test
    void theGridLoadsTheHeatsCarsAndSendsOnlyWarmUpCrossings() {
        HeatTracker t = tracker();
        t.update(heat(7, "GRID"), 0);
        assertThat(t.carCount()).isEqualTo(3);
        var reads = t.drain(30_000);
        assertThat(reads.size()).isLessThanOrEqualTo(3);
        assertThat(reads).allSatisfy(e -> assertThat(e.transponder()).isIn("1001", "2001", "1002", "1003"));
        assertThat(t.drain(31_000)).isEmpty();
    }

    @Test
    void runningSendsEveryCarLappingAndNoneBeforeTheStart() {
        HeatTracker t = tracker();
        t.update(heat(7, "GRID"), 0);
        t.drain(30_000);
        t.update(heat(7, "RUNNING"), 40_000);
        assertThat(t.drain(40_100)).isEmpty();
        var reads = t.drain(160_000);
        assertThat(reads.stream().map(HeatTracker.Emission::transponder).distinct().count()).isEqualTo(3);
        assertThat(reads).isSortedAccordingTo((a, b) -> Double.compare(a.read().timeMs(), b.read().timeMs()));
    }

    @Test
    void aStoppedRaceSendsNothingAndEveryCarComesBackAfterTheResumeWithoutBunching() {
        for (long seed = 0; seed < 50; seed++) {
            HeatTracker t = new HeatTracker(12_000, new Random(seed));
            t.update(heat(7, "RUNNING"), 0);
            t.drain(60_000);
            t.update(heat(7, "STOPPED"), 60_000);
            assertThat(t.drain(100_000)).isEmpty();
            t.update(heat(7, "RUNNING"), 100_000);
            var after = t.drain(100_300);
            assertThat(after).as("seed %d", seed).isEmpty();
            var later = t.drain(250_000);
            // Every car crosses again soon after the resume, none earlier than half a second after it
            assertThat(later.stream().map(HeatTracker.Emission::transponder).distinct().count())
                    .as("seed %d", seed).isEqualTo(3);
            // And no car's laps bunch up: at least 5 s between a car's own crossings
            Map<String, Double> last = new HashMap<>();
            for (HeatTracker.Emission e : later) {
                if (e.read().ghost()) {
                    continue;
                }
                Double before = last.put(e.transponder(), e.read().timeMs());
                if (before != null) {
                    assertThat(e.read().timeMs() - before).as("seed %d", seed).isGreaterThan(5_000);
                }
                assertThat(e.read().timeMs()).isGreaterThanOrEqualTo(100_500);
            }
        }
    }

    @Test
    void aNewRaceOrAFinishedOneDropsTheCars() {
        HeatTracker t = tracker();
        t.update(heat(7, "RUNNING"), 0);
        t.update(heat(7, "FINISHED"), 10_000);
        assertThat(t.carCount()).isZero();
        t.update(heat(8, "GRID"), 20_000);
        assertThat(t.raceId()).isEqualTo(8);
    }

    @Test
    void theJumpStartChanceCanBeSet() {
        int early = 0;
        for (long seed = 0; seed < 50; seed++) {
            HeatTracker t = new HeatTracker(12_000, new Random(seed), 1.0);
            t.update(heat(1, "RUNNING"), 0);
            early += t.drain(1_400).size();
        }
        assertThat(early).isEqualTo(150);
        HeatTracker none = new HeatTracker(12_000, new Random(1), 0.0);
        none.update(heat(1, "RUNNING"), 0);
        assertThat(none.drain(1_400)).isEmpty();
    }

    @Test
    void aJumpStartHappensForAFewCarsOnly() {
        int early = 0;
        int total = 0;
        for (long seed = 0; seed < 300; seed++) {
            HeatTracker t = new HeatTracker(12_000, new Random(seed));
            t.update(heat(1, "RUNNING"), 0);
            early += t.drain(1_400).size();
            total += 3;
        }
        assertThat(early / (double) total).isBetween(0.005, 0.08);
    }
}
