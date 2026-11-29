package dev.monkeypatch.rctiming.domain.round;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Adding up rounds of finals from the places each round gave (#865). */
class FinalsRoundScoringTest {

    private static FinalLegScoring.Placed placed(int place, int laps, long timeMs) {
        return new FinalLegScoring.Placed(place, new FinalLegScoring.Run(laps, timeMs));
    }

    @Test
    void thePlaceIsThePointsEvenWhenALowerFinalRanMoreLaps() {
        var round = Map.of(1L, placed(1, 10, 300_000), 2L, placed(2, 20, 300_000));

        assertThat(FinalLegScoring.rankPlaced(List.of(round), List.of(1L, 2L), 0))
                .extracting(FinalLegScoring.Standing::entryId).containsExactly(1L, 2L);
    }

    @Test
    void aTieGoesToTheBestSingleRoundThenTheMostLaps() {
        var first = Map.of(1L, placed(1, 10, 300_000), 2L, placed(2, 10, 300_000), 3L, placed(3, 10, 300_000));
        var second = Map.of(1L, placed(3, 10, 300_000), 2L, placed(2, 10, 300_000), 3L, placed(1, 12, 300_000));

        assertThat(FinalLegScoring.rankPlaced(List.of(first, second), List.of(1L, 2L, 3L), 0))
                .extracting(FinalLegScoring.Standing::entryId).containsExactly(3L, 1L, 2L);
    }

    @Test
    void aDriverWhoMissedARoundScoresOneMoreThanTheField() {
        var first = Map.of(1L, placed(1, 10, 300_000), 2L, placed(2, 10, 300_000));
        var second = Map.of(2L, placed(1, 10, 300_000));

        var standings = FinalLegScoring.rankPlaced(List.of(first, second), List.of(1L, 2L), 0);

        assertThat(standings).extracting(FinalLegScoring.Standing::entryId).containsExactly(2L, 1L);
        assertThat(standings.get(1).points()).isEqualTo(4);
    }
}
