package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.dayplan.SpanLengthEstimator.ClassLoad;
import dev.monkeypatch.rctiming.domain.dayplan.SpanLengthEstimator.Estimate;
import dev.monkeypatch.rctiming.domain.dayplan.SpanLengthEstimator.GroupInput;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.StartType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The suggested length of a span from entries and formats (#869). */
class SpanLengthEstimatorTest {

    /** Bump Up: 3 heats of 5 minutes, grid 10, finals run twice, at most 6 cars in a heat. */
    private static BumpUpConfig bumpUp(int maxCars) {
        return bumpUp(maxCars, 1);
    }

    private static BumpUpConfig bumpUp(int maxCars, int qualifyingHeats) {
        return new BumpUpConfig(qualifyingHeats, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID, QualifyingType.ROUND_BY_ROUND,
                2, 5, 2, 0, maxCars);
    }

    private static GroupInput group(int rounds, boolean mixed, ClassLoad... classes) {
        return new GroupInput(rounds, mixed, List.of(classes));
    }

    @Test
    void qualifyingIsHeatsPerRoundTimesRoundsTimesHeatLengthPlusGaps() {
        // 14 entries at most 6 a heat: 3 heats a round; the format's 3 qualifying heats = 9 heats of 5 minutes, 8 gaps
        Estimate e = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 60, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 14, bumpUp(6, 3)))));

        assertThat(e.minutes()).isEqualTo(45 + 8);
        assertThat(e.gapMinutes()).isEqualTo(8);
        assertThat(e.lines()).singleElement().satisfies(line -> {
            assertThat(line.races()).isEqualTo(9);
            assertThat(line.working()).contains("14 entries", "3 heats a round", "3 rounds", "5 min");
        });
    }

    @Test
    void aLargerHeatSizeNeedsFewerHeats() {
        Estimate small = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 0, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 12, bumpUp(4)))));
        Estimate large = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 0, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 12, bumpUp(12)))));

        assertThat(small.minutes()).isEqualTo(3 * 5);
        // A class with twice the minimum cars still gets two heats, so the marshals have a heat to marshal
        assertThat(large.minutes()).isEqualTo(2 * 5);
    }

    @Test
    void classesOfAMixedGroupShareHeatsAndOthersRaceTheirOwn() {
        ClassLoad a = new ClassLoad(1L, 5, bumpUp(6));
        ClassLoad b = new ClassLoad(2L, 5, bumpUp(6));

        Estimate mixed = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 0, null, 2, List.of(group(1, true, a, b)));
        Estimate separate = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 0, null, 2, List.of(group(1, false, a, b)));

        assertThat(mixed.lines()).hasSize(1);
        assertThat(mixed.minutes()).isEqualTo(2 * 5);
        assertThat(separate.lines()).hasSize(2);
        // Each class of 5 still splits in two heats (at least 2 cars each), so four heats against the mixed group's two
        assertThat(separate.minutes()).isEqualTo(4 * 5);
    }

    @Test
    void aPracticeSpansOwnHeatLengthBeatsTheFormat() {
        Estimate e = SpanLengthEstimator.estimate(SpanType.SEEDED_PRACTICE, 0, 3, 2,
                List.of(group(2, false, new ClassLoad(1L, 6, bumpUp(6)))));

        // 6 cars split in two heats, two rounds
        assertThat(e.minutes()).isEqualTo(2 * 2 * 3);
    }

    @Test
    void bumpUpFinalsAreTheGridsNeededRunInRounds() {
        // 14 entries on a grid of 10: 2 finals, run twice = 4 races of 5 minutes
        Estimate e = SpanLengthEstimator.estimate(SpanType.FINALS, 0, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 14, bumpUp(6)))));

        assertThat(e.minutes()).isEqualTo(4 * 5);
    }

    @Test
    void bumpUpFinalsLeaveRoomForTheBumpSpots() {
        // 25 entries, grid 10, 3 bump spots: 10 + 7 + 7 = 24 is one short, so four finals; once only: 4 x 5 min
        BumpUpConfig once = new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 1, 0, 6);

        Estimate e = SpanLengthEstimator.estimate(SpanType.FINALS, 0, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 25, once))));

        assertThat(e.minutes()).isEqualTo(4 * 5);
    }

    @Test
    void pointsFinalsAddTheAFinalsExtraLegs() {
        PointsFinalsConfig points = new PointsFinalsConfig(3, 3, 8, 5, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 0, false, false, 0, 0, false, 3, 2);

        Estimate e = SpanLengthEstimator.estimate(SpanType.FINALS, 0, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 24, points))));

        // 3 finals plus the A final's 2 extra legs, 8 minutes each
        assertThat(e.minutes()).isEqualTo(5 * 8);
    }

    @Test
    void qualifyingRoundsComeFromEachClassFormatNotTheGroupsRoundsBox() {
        // The group says 1 round, but each class's format asks for its own qualifying heats: 3 and 4
        PointsFinalsConfig fourHeats = new PointsFinalsConfig(4, 3, 8, 5, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 0, false, false, 0, 0, false, 3, 2);
        Estimate e = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 0, null, 2,
                List.of(group(1, false, new ClassLoad(1L, 1, bumpUp(6, 3)), new ClassLoad(2L, 1, fourHeats))));

        assertThat(e.lines()).extracting(SpanLengthEstimator.Line::races).containsExactly(3, 4);
    }

    @Test
    void aMixedQualifyingGroupRunsTheMostRoundsAnyClassAsksFor() {
        PointsFinalsConfig fourHeats = new PointsFinalsConfig(4, 3, 8, 5, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 0, false, false, 0, 0, false, 3, 2);
        Estimate e = SpanLengthEstimator.estimate(SpanType.QUALIFYING, 0, null, 2,
                List.of(group(1, true, new ClassLoad(1L, 1, bumpUp(6, 3)), new ClassLoad(2L, 1, fourHeats))));

        assertThat(e.lines()).singleElement().satisfies(line -> assertThat(line.races()).isEqualTo(4));
    }

    @Test
    void freePracticeAndBreaksAreNotMeasured() {
        List<GroupInput> groups = List.of(group(1, false, new ClassLoad(1L, 10, bumpUp(6))));

        assertThat(SpanLengthEstimator.estimate(SpanType.FREE_PRACTICE, 0, null, 2, groups)).isNull();
        assertThat(SpanLengthEstimator.estimate(SpanType.BREAK, 0, null, 2, groups)).isNull();
    }

    @Test
    void aSpanWithNoEntriesHasNothingToMeasure() {
        assertThat(SpanLengthEstimator.estimate(SpanType.QUALIFYING, 60, null, 2,
                List.of(group(3, false, new ClassLoad(1L, 0, bumpUp(6)))))).isNull();
    }
}
