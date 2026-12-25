package dev.monkeypatch.rctiming.query.championship;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChampionshipProjectionTest {

    private static final Map<Integer, Integer> SCALE = Map.of(1, 10, 2, 8, 3, 6, 4, 4);

    private static StandingsRowDto row(long driver, String name, int points, int position) {
        RoundResultDto round = new RoundResultDto(1, 1L, "Round 1", position, points, false, false);
        return new StandingsRowDto(driver, name, 5L, points, position, List.of(round));
    }

    private static List<StandingsRowDto> before() {
        return List.of(row(1, "Ann", 10, 1), row(2, "Bob", 8, 2), row(3, "Cat", 6, 3));
    }

    @Test
    void projectScoresTheEventPlacesIntoTheTable() {
        List<StandingsRowDto> table = ChampionshipProjection.project(before(), null, SCALE, 2, 2L, "Round 2",
                Map.of(1L, 3, 2L, 1, 3L, 2));

        assertThat(table).extracting(StandingsRowDto::driverId).containsExactly(2L, 1L, 3L);
        assertThat(table).extracting(StandingsRowDto::totalPoints).containsExactly(18, 16, 14);
    }

    @Test
    void bestXDropsTheWorstRoundAndKeepsTheRest() {
        List<StandingsRowDto> table = ChampionshipProjection.project(before(), 1, SCALE, 2, 2L, "Round 2",
                Map.of(1L, 4, 2L, 1, 3L, 2));

        // Ann keeps her round 1 win over a 4th; Bob and Cat take their better round
        assertThat(table).extracting(StandingsRowDto::totalPoints).containsExactly(10, 10, 8);
    }

    @Test
    void needsGiveThePositionAtEachPlaceAndTheWorstPlaceToHold() {
        List<ChampionshipProjection.Needs> needs = ChampionshipProjection.needs(before(), null, SCALE, 2, 2L,
                "Round 2", Map.of(1L, 1, 2L, 2, 3L, 3), 3);

        ChampionshipProjection.Needs cat = needs.stream().filter(n -> n.driverId() == 3L).findFirst().orElseThrow();
        assertThat(cat.projectedPlace()).isEqualTo(3);
        assertThat(cat.projectedPosition()).isEqualTo(3);
        // Winning ties Cat with Bob on 16 points and her win beats Bob's seconds on countback; 2nd is not enough
        assertThat(cat.worstPlaceFor(2)).isEqualTo(1);
        assertThat(cat.worstPlaceFor(1)).isZero();
        assertThat(cat.worstPlaceFor(3)).isEqualTo(3);
        ChampionshipProjection.Needs bob = needs.stream().filter(n -> n.driverId() == 2L).findFirst().orElseThrow();
        assertThat(bob.worstPlaceFor(2)).isEqualTo(3);
    }
}
