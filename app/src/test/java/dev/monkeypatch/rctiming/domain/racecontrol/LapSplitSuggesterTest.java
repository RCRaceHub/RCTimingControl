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

    /** Kevin's heat (#1037): laps of about 13 s with lap 3 split into 8.8 s and 4.4 s by a hand tap and the decoder. */
    private static List<TimedLap> kevinsLaps() {
        List<TimedLap> laps = new ArrayList<>();
        long[] times = {13_000, 13_100, 8_766, 4_413, 13_200, 12_900, 13_000};
        for (int i = 0; i < times.length; i++) {
            laps.add(new TimedLap(i + 1, times[i]));
        }
        return laps;
    }

    @Test
    void flagsAShortLapThatWithTheNextMakesOneNormalLap() {
        Map<Long, Map<Integer, LapSplitSuggester.ShortLap>> result =
                LapSplitSuggester.suggestShort(Map.of(6L, kevinsLaps()));

        assertThat(result.get(6L)).containsOnlyKeys(3);
        assertThat(result.get(6L).get(3).combinedMs()).isEqualTo(13_179);
        assertThat(result.get(6L).get(3).medianMs()).isEqualTo(13_000);
    }

    @Test
    void doesNotFlagAShortLapWhenOtherCarsWereQuickOnItToo() {
        Map<Long, List<TimedLap>> input = Map.of(6L, kevinsLaps(), 1L, kevinsLaps(), 2L, kevinsLaps());

        assertThat(LapSplitSuggester.suggestShort(input)).isEmpty();
    }

    @Test
    void doesNotFlagAShortLapFollowedByALongOneOrACarWithTooFewLaps() {
        List<TimedLap> shortThenLong = List.of(new TimedLap(1, 13_000), new TimedLap(2, 13_000), new TimedLap(3, 5_000),
                new TimedLap(4, 20_000), new TimedLap(5, 13_000));
        assertThat(LapSplitSuggester.suggestShort(Map.of(6L, shortThenLong))).isEmpty();
        assertThat(LapSplitSuggester.suggestShort(Map.of(6L, kevinsLaps().subList(2, 4)))).isEmpty();
    }

    @Test
    void doesNotFlagAShortLapWhoseNextLapIsNotTheFollowingLapNumber() {
        List<TimedLap> gap = List.of(new TimedLap(1, 13_000), new TimedLap(2, 13_000), new TimedLap(3, 8_766),
                new TimedLap(5, 4_413), new TimedLap(6, 13_000));

        // Lap 3 is not paired with lap 5, which is not the next lap
        assertThat(LapSplitSuggester.suggestShort(Map.of(6L, gap)).getOrDefault(6L, Map.of())).doesNotContainKey(3);
    }
}
