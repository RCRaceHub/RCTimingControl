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

    private static HeatTracker.Heat staggered(String status, double startedAtMs) {
        return new HeatTracker.Heat(3, status, List.of(List.of("1001"), List.of("1002"), List.of("1003")), 5_000, 200,
                startedAtMs);
    }

    private static double firstCrossing(List<HeatTracker.Emission> reads, String transponder) {
        return reads.stream().filter(e -> e.transponder().equals(transponder) && !e.read().ghost())
                .mapToDouble(e -> e.read().timeMs()).min().orElseThrow();
    }

    @Test
    void inAStaggerStartEachCarSetsOffAfterItsOwnCall() {
        for (long seed = 0; seed < 50; seed++) {
            HeatTracker t = new HeatTracker(12_000, new Random(seed), 0.0);
            t.update(staggered("GRID", 0), 0);
            t.drain(30_000);
            t.update(staggered("RUNNING", 100_000), 100_500);
            var reads = t.drain(160_000);
            // Car n is called at start + n * 5 s (+ 0.2 s start line to loop) and crosses after it, none before
            for (int n = 0; n < 3; n++) {
                double first = firstCrossing(reads, "100" + (n + 1));
                assertThat(first).as("seed %d car %d", seed, n).isGreaterThanOrEqualTo(100_000 + n * 5_000 + 200);
                assertThat(first).as("seed %d car %d", seed, n).isLessThan(100_000 + n * 5_000 + 200 + 2_500);
            }
        }
    }

    @Test
    void aWithdrawnEntrysSlotIsStillCountedSoTheCarsAfterItAreNotEarly() {
        // Three listed entries, but the second place in the call order was a withdrawn driver's
        var heat = new HeatTracker.Heat(3, "RUNNING", List.of(List.of("1001"), List.of("1002"), List.of("1003")),
                5_000, 0, 100_000, List.of(0, 1, 3));
        for (long seed = 0; seed < 50; seed++) {
            HeatTracker t = new HeatTracker(12_000, new Random(seed), 0.0);
            t.update(heat, 100_100);
            var reads = t.drain(160_000);
            assertThat(firstCrossing(reads, "1003")).as("seed %d", seed).isGreaterThanOrEqualTo(100_000 + 3 * 5_000);
        }
    }

    @Test
    void inAStaggerStartOnlyAJumpStartCrossesBeforeItsCall() {
        HeatTracker t = new HeatTracker(12_000, new Random(3), 1.0);
        t.update(staggered("GRID", 0), 0);
        t.update(staggered("RUNNING", 100_000), 100_100);
        var reads = t.drain(160_000);
        // The first car has no call to be early for; the others cross 1.5 to 4 s before theirs
        assertThat(firstCrossing(reads, "1001")).isGreaterThanOrEqualTo(100_200);
        for (int n = 1; n < 3; n++) {
            double slot = 100_000 + n * 5_000 + 200;
            double first = firstCrossing(reads, "100" + (n + 1));
            assertThat(first).isBetween(slot - 4_000, slot - 1_500);
        }
    }

    @Test
    void aCallAlreadyGoneByWhenTheStartIsSeenCrossesAtOnce() {
        HeatTracker t = new HeatTracker(12_000, new Random(5), 0.0);
        t.update(staggered("GRID", 0), 0);
        t.update(staggered("RUNNING", 100_000), 120_000);
        var reads = t.drain(125_000);
        assertThat(reads).isNotEmpty().allSatisfy(e -> assertThat(e.read().timeMs()).isGreaterThan(120_000));
    }

    @Test
    void theStartTimeIsWorkedOutFromTheRaceClockOnThisMachine() {
        assertThat(RctcHeatSource.startedAtMs(1_000_000, 12_000)).isEqualTo(988_000);
        assertThat(RctcHeatSource.startedAtMs(1_000_000, 0)).isZero();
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

    /**
     * Seen live: a warm-up crossing of the last car was still queued when the race started, because the simulator
     * only learns of the start at its next poll. RCTC took it as the car's start, 23 s before its call.
     */
    @Test
    void noCarCrossesBeforeItsCallBecauseAWarmUpLandedAfterTheStart() {
        long startMs = 12_000;
        long seenMs = 13_000;
        for (long seed = 0; seed < 300; seed++) {
            HeatTracker t = new HeatTracker(12_000, new Random(seed), 0.0);
            t.update(staggered("GRID", 0), 0);
            for (long now = 0; now <= 60_000; now += 20) {
                if (now == seenMs) {
                    t.update(staggered("RUNNING", startMs), now);
                }
                for (HeatTracker.Emission e : t.drain(now)) {
                    int car = e.transponder().charAt(3) - '1';
                    // Car n's call is start + n * 5 s; the first car's slot is the start itself
                    double slot = startMs + car * 5_000 + 200;
                    if (e.read().timeMs() >= startMs) {
                        assertThat(e.read().timeMs()).as("seed %d car %d", seed, car).isGreaterThanOrEqualTo(slot - 250);
                    }
                }
            }
        }
    }
}
