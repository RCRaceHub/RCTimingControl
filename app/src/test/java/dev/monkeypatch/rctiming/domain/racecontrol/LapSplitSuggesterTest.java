package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.racecontrol.LapSplitSuggester.Suggestion;
import dev.monkeypatch.rctiming.domain.racecontrol.LapSplitSuggester.TimedLap;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LapSplitSuggesterTest {

    /** Laps of {@code normalMs} each, with lap {@code longLap} (1-based) replaced by {@code longMs}. */
    private static List<TimedLap> laps(int count, long normalMs, int longLap, long longMs) {
        List<TimedLap> laps = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            laps.add(new TimedLap(n, n == longLap ? longMs : normalMs));
        }
        return laps;
    }

    @Test
    void flagsALapAboutTwiceTheCarsMedianAndSuggestsTheMiddle() {
        Map<Long, List<TimedLap>> input = Map.of(
                4L, laps(8, 20_900, 6, 41_900),
                1L, laps(8, 20_500, 0, 0),
                2L, laps(8, 20_600, 0, 0));

        Map<Long, Map<Integer, Suggestion>> result = LapSplitSuggester.suggest(input);

        assertThat(result).containsOnlyKeys(4L);
        assertThat(result.get(4L)).containsOnlyKeys(6);
        assertThat(result.get(4L).get(6).firstPartMs()).isEqualTo(20_950);
        assertThat(result.get(4L).get(6).medianMs()).isEqualTo(20_900);
    }

    @Test
    void doesNotFlagALapThatWasSlowForMostOtherCarsToo() {
        // A crash on lap 6 slowed every car down: that is not a missed crossing
        Map<Long, List<TimedLap>> input = Map.of(
                4L, laps(8, 20_000, 6, 40_000),
                1L, laps(8, 20_000, 6, 32_000),
                2L, laps(8, 20_000, 6, 30_000));

        assertThat(LapSplitSuggester.suggest(input)).isEmpty();
    }

    @Test
    void doesNotFlagALapThatIsOnlySlightlyLongOrMuchTooLong() {
        Map<Long, List<TimedLap>> input = Map.of(
                1L, laps(8, 20_000, 3, 30_000),
                2L, laps(8, 20_000, 3, 70_000));

        assertThat(LapSplitSuggester.suggest(input)).isEmpty();
    }

    @Test
    void doesNotFlagACarWithTooFewLapsToJudge() {
        Map<Long, List<TimedLap>> input = Map.of(1L, laps(2, 20_000, 1, 41_000));

        assertThat(LapSplitSuggester.suggest(input)).isEmpty();
    }

    @Test
    void flagsALapWhenOnlyOneOtherCarIsSlowOnIt() {
        // One other car is too few to call it a caution
        Map<Long, List<TimedLap>> input = Map.of(
                4L, laps(8, 20_000, 5, 40_000),
                1L, laps(8, 20_000, 5, 30_000));

        assertThat(LapSplitSuggester.suggest(input)).containsOnlyKeys(4L);
    }
}
