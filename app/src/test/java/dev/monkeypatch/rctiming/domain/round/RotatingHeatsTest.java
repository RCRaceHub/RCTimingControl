package dev.monkeypatch.rctiming.domain.round;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class RotatingHeatsTest {

    private static List<Long> drivers(int n) {
        return LongStream.rangeClosed(1, n).boxed().collect(Collectors.toList());
    }

    @Test
    void everyRoundSeatsEveryDriverOnceInEvenHeats() {
        List<List<List<Long>>> plan = RotatingHeats.plan(drivers(23), 3, 6);

        assertThat(plan).hasSize(6);
        for (List<List<Long>> round : plan) {
            assertThat(round).extracting(List::size).containsExactlyInAnyOrder(8, 8, 7);
            assertThat(round.stream().flatMap(List::stream).collect(Collectors.toSet())).hasSize(23);
        }
    }

    @Test
    void roundOneIsTheSnakeDraft() {
        List<List<List<Long>>> plan = RotatingHeats.plan(drivers(6), 2, 2);

        assertThat(plan.get(0)).containsExactly(List.of(1L, 4L, 5L), List.of(2L, 3L, 6L));
    }

    @Test
    void theSameInputAlwaysGivesTheSameHeats() {
        assertThat(RotatingHeats.plan(drivers(30), 3, 6)).isEqualTo(RotatingHeats.plan(drivers(30), 3, 6));
    }

    @Test
    void driversMeetMoreRivalsThanRepeatingTheFirstRoundsHeats() {
        List<List<List<Long>>> plan = RotatingHeats.plan(drivers(40), 4, 6);

        // Repeating round 1 would let each driver meet only the 9 others in their heat
        int fewest = drivers(40).stream().mapToInt(d -> RotatingHeats.distinctRivals(plan, d)).min().orElseThrow();
        assertThat(fewest).isGreaterThan(25);
    }

    @Test
    void aDriverStartingAtTheBackMovesForwardNextRound() {
        List<List<List<Long>>> plan = RotatingHeats.plan(drivers(20), 2, 3);
        List<Long> roundOneHeat = plan.get(0).get(0);
        Long onPole = roundOneHeat.get(0);
        Long atBack = roundOneHeat.get(roundOneHeat.size() - 1);

        List<Long> samePeople = new ArrayList<>();
        plan.get(1).forEach(samePeople::addAll);
        int poleSlot = plan.get(1).stream().filter(h -> h.contains(onPole)).findFirst().orElseThrow().indexOf(onPole);
        int backSlot = plan.get(1).stream().filter(h -> h.contains(atBack)).findFirst().orElseThrow().indexOf(atBack);
        assertThat(new HashSet<>(samePeople)).hasSize(20);
        assertThat(backSlot).isLessThan(poleSlot + roundOneHeat.size());
    }

    @Test
    void oneHeatJustRotatesTheGrid() {
        List<List<List<Long>>> plan = RotatingHeats.plan(drivers(5), 1, 3);

        assertThat(plan).allSatisfy(round -> assertThat(round).hasSize(1));
        assertThat(plan.get(1).get(0).get(0)).as("last on the grid in round 1 is on pole in round 2").isEqualTo(5L);
    }

    @Test
    void planFromKeepsAnArrangedRoundOneAndItsHeatSizes() {
        List<List<Long>> arranged = List.of(List.of(1L, 2L, 3L, 4L), List.of(5L, 6L));

        List<List<List<Long>>> plan = RotatingHeats.planFrom(arranged, 4);

        assertThat(plan.get(0)).isEqualTo(arranged);
        for (List<List<Long>> round : plan) {
            assertThat(round).extracting(List::size).containsExactly(4, 2);
            assertThat(round.stream().flatMap(List::stream).collect(Collectors.toSet())).hasSize(6);
        }
    }
}
