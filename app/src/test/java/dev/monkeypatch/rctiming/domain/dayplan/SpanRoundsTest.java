package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SpanRoundsTest {

    private static BumpUpConfig bumpUp(int qualifyingHeats) {
        return new BumpUpConfig(qualifyingHeats, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID,
                QualifyingType.ROUND_BY_ROUND, 2, 5, 2, 0, 6);
    }

    @Test
    void aQualifyingSpanTakesTheFormatsHeatsOverTheGroupsRounds() {
        assertThat(SpanRounds.of(SpanType.QUALIFYING, 1, List.of(bumpUp(5)))).isEqualTo(5);
    }

    @Test
    void aMixedGroupTakesTheMostAnyFormatAsksFor() {
        assertThat(SpanRounds.of(SpanType.QUALIFYING, 1, List.of(bumpUp(3), bumpUp(4)))).isEqualTo(4);
    }

    @Test
    void otherSpansAndMissingFormatsUseTheGroupsRoundsCappedAtTen() {
        assertThat(SpanRounds.of(SpanType.SEEDED_PRACTICE, 2, List.of(bumpUp(5)))).isEqualTo(2);
        assertThat(SpanRounds.of(SpanType.QUALIFYING, 3, Arrays.asList((RaceFormatConfig) null))).isEqualTo(3);
        assertThat(SpanRounds.of(SpanType.QUALIFYING, 50, List.of())).isEqualTo(10);
    }

    @Test
    void aFormatsOwnHeatsAreNotCutToTheGroupLimit() {
        assertThat(SpanRounds.of(SpanType.QUALIFYING, 1, List.of(bumpUp(12)))).isEqualTo(12);
    }
}
