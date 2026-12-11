package dev.monkeypatch.rctiming.timing.voice;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import dev.monkeypatch.rctiming.timing.voice.DriverCue.Segment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DriverCueBuilderTest {

    private static final long NOW = 1_000L;

    /** A row for a car with the fields the builder reads; the rest are filler. */
    private static LiveTimingRowDto row(long entryId, String name, int position, int laps, Long lastLap, Long bestLap,
                                        Long overallFastest, Long gapAhead, long penaltyMs, boolean finished) {
        return new LiveTimingRowDto(entryId, name, String.valueOf(entryId), position, laps, 0L, lastLap, bestLap,
                lastLap, overallFastest, 0, 0, null, gapAhead, null, finished, penaltyMs, null, false);
    }

    private static LiveTimingRowDto row(long entryId, String name, int position, int laps, Long lastLap, Long bestLap,
                                        Long gapAhead) {
        return row(entryId, name, position, laps, lastLap, bestLap, 11_000L, gapAhead, 0, false);
    }

    private static List<String> texts(DriverCue cue) {
        return cue.segments().stream().map(Segment::text).toList();
    }

    @Test
    void firstTableSpeaksNothing() {
        DriverCueBuilder builder = new DriverCueBuilder();

        List<DriverCue> cues = builder.advance(List.of(row(1, "Sam", 1, 3, 12_300L, 12_000L, null)), NOW);

        assertThat(cues).isEmpty();
    }

    @Test
    void aCountedLapGivesTheLapTimeAndPersonalBest() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 1, 1, 12_800L, 12_800L, null)), NOW);

        List<DriverCue> cues = builder.advance(List.of(row(1, "Sam", 1, 2, 12_300L, 12_300L, null)), NOW);

        assertThat(cues).hasSize(1);
        assertThat(cues.get(0).entryId()).isEqualTo(1);
        assertThat(texts(cues.get(0))).containsExactly("12 point 3", "personal best");
    }

    @Test
    void aSlowerLapSaysHowMuchSlowerThanTheBest() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 1, 2, 12_000L, 12_000L, null)), NOW);

        List<DriverCue> cues = builder.advance(List.of(row(1, "Sam", 1, 3, 12_300L, 12_000L, null)), NOW);

        assertThat(texts(cues.get(0))).containsExactly("12 point 3", "plus point 3");
    }

    @Test
    void theFastestLapOfTheRaceIsCalledAsSuch() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 1, 1, 12_800L, 12_800L, null)), NOW);

        List<DriverCue> cues = builder.advance(
                List.of(row(1, "Sam", 1, 2, 12_000L, 12_000L, 12_000L, null, 0, false)), NOW);

        assertThat(texts(cues.get(0))).containsExactly("12 point 0", "fastest lap");
    }

    @Test
    void theGapAheadNamesTheCarAndSaysClosingWhenItShrank() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(
                row(2, "Priya", 1, 2, 12_000L, 12_000L, null),
                row(1, "Sam", 2, 2, 12_300L, 12_300L, 2_000L)), NOW);

        List<DriverCue> cues = builder.advance(List.of(
                row(2, "Priya", 1, 2, 12_000L, 12_000L, null),
                row(1, "Sam", 2, 3, 12_100L, 12_100L, 1_400L)), NOW);

        DriverCue sam = cues.stream().filter(c -> c.entryId() == 1).findFirst().orElseThrow();
        Segment ahead = sam.segments().stream().filter(s -> s.kind().equals("ahead")).findFirst().orElseThrow();
        assertThat(ahead.text()).isEqualTo("Priya, 1 point 4 ahead, closing");
        assertThat(ahead.gapMs()).isEqualTo(1_400L);
        assertThat(ahead.closing()).isTrue();
    }

    @Test
    void theGapBehindUsesTheFollowersGap() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(
                row(1, "Sam", 1, 2, 12_000L, 12_000L, null),
                row(2, "Chris", 2, 2, 12_300L, 12_300L, 900L)), NOW);

        List<DriverCue> cues = builder.advance(List.of(
                row(1, "Sam", 1, 3, 12_000L, 12_000L, null),
                row(2, "Chris", 2, 2, 12_300L, 12_300L, 800L)), NOW);

        DriverCue sam = cues.stream().filter(c -> c.entryId() == 1).findFirst().orElseThrow();
        Segment behind = sam.segments().stream().filter(s -> s.kind().equals("behind")).findFirst().orElseThrow();
        assertThat(behind.text()).startsWith("Chris, point 8 behind");
    }

    @Test
    void aChangeOfPlaceIsCalled() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(
                row(2, "Priya", 1, 2, 12_000L, 12_000L, null),
                row(1, "Sam", 2, 2, 12_300L, 12_300L, 1_000L)), NOW);

        List<DriverCue> cues = builder.advance(List.of(
                row(1, "Sam", 1, 3, 12_000L, 12_000L, null),
                row(2, "Priya", 2, 2, 12_000L, 12_000L, 500L)), NOW);

        DriverCue sam = cues.stream().filter(c -> c.entryId() == 1).findFirst().orElseThrow();
        assertThat(texts(sam)).contains("up to first");
    }

    @Test
    void aTableWithNoNewLapSpeaksNothing() {
        DriverCueBuilder builder = new DriverCueBuilder();
        List<LiveTimingRowDto> rows = List.of(row(1, "Sam", 1, 2, 12_000L, 12_000L, null));
        builder.advance(rows, NOW);

        assertThat(builder.advance(rows, NOW)).isEmpty();
    }

    @Test
    void aNewTimePenaltyIsCalledOnce() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 1, 2, 12_000L, 12_000L, 11_000L, null, 0, false)), NOW);
        List<LiveTimingRowDto> penalised = List.of(row(1, "Sam", 1, 2, 12_000L, 12_000L, 11_000L, null, 5_000, false));

        List<DriverCue> first = builder.advance(penalised, NOW);
        List<DriverCue> second = builder.advance(penalised, NOW);

        assertThat(first).hasSize(1);
        assertThat(first.get(0).kind()).isEqualTo("penalty");
        assertThat(texts(first.get(0))).containsExactly("Penalty, 5 seconds");
        assertThat(second).isEmpty();
    }

    @Test
    void takingTheFlagGivesTheFinishingPlace() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 3, 9, 12_000L, 12_000L, 11_000L, 1_000L, 0, false)), NOW);

        List<DriverCue> cues = builder.advance(
                List.of(row(1, "Sam", 3, 10, 12_000L, 12_000L, 11_000L, 1_000L, 0, true)), NOW);

        assertThat(cues).hasSize(1);
        assertThat(cues.get(0).kind()).isEqualTo("flag");
        assertThat(texts(cues.get(0))).contains("Flag. Finished third");
    }

    @Test
    void aCarFirstSeenAfterTheFirstTableStartsFromZeroLaps() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 1, 1, 12_000L, 12_000L, null)), NOW);

        List<DriverCue> cues = builder.advance(List.of(
                row(1, "Sam", 1, 1, 12_000L, 12_000L, null),
                row(2, "Priya", 2, 1, 13_000L, 13_000L, 900L)), NOW);

        assertThat(cues).hasSize(1);
        assertThat(cues.get(0).entryId()).isEqualTo(2);
    }

    @Test
    void aRestartStartsAgainWithoutSpeakingAndThenSpeaksOnTheNextLap() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 1, 5, 12_000L, 12_000L, null)), NOW);

        List<DriverCue> afterRestart = builder.advance(List.of(row(1, "Sam", 1, 0, null, null, null)), NOW);
        List<DriverCue> nextLap = builder.advance(List.of(row(1, "Sam", 1, 1, 12_500L, 12_500L, null)), NOW);

        assertThat(afterRestart).isEmpty();
        assertThat(nextLap).hasSize(1);
    }

    @Test
    void theGapTrendComparesWithTheCarsLastCountedLapNotTheLastTable() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(
                row(2, "Priya", 1, 2, 12_000L, 12_000L, null),
                row(1, "Sam", 2, 2, 12_300L, 12_300L, 2_000L)), NOW);
        // Only the leader crosses: Sam's gap changes in the table but Sam has not counted a lap
        builder.advance(List.of(
                row(2, "Priya", 1, 3, 12_000L, 12_000L, null),
                row(1, "Sam", 2, 2, 12_300L, 12_300L, 1_000L)), NOW);

        List<DriverCue> cues = builder.advance(List.of(
                row(2, "Priya", 1, 3, 12_000L, 12_000L, null),
                row(1, "Sam", 2, 3, 12_300L, 12_300L, 1_940L)), NOW);

        Segment ahead = cues.get(0).segments().stream().filter(s -> s.kind().equals("ahead")).findFirst().orElseThrow();
        assertThat(ahead.text()).isEqualTo("Priya, 1 point 9 ahead");
    }

    @Test
    void takingTheFlagDoesNotAlsoCallAChangeOfPlace() {
        DriverCueBuilder builder = new DriverCueBuilder();
        builder.advance(List.of(row(1, "Sam", 3, 9, 12_000L, 12_000L, 11_000L, 1_000L, 0, false)), NOW);

        List<DriverCue> cues = builder.advance(
                List.of(row(1, "Sam", 2, 10, 12_000L, 12_000L, 11_000L, 1_000L, 0, true)), NOW);

        assertThat(texts(cues.get(0))).doesNotContain("up to second").contains("Flag. Finished second");
    }
}
