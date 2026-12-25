package dev.monkeypatch.rctiming.query.prediction;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlacePredictorTest {

    private static List<PlacePredictor.Driver> field(int size, List<Integer>... places) {
        List<PlacePredictor.Driver> drivers = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            drivers.add(new PlacePredictor.Driver(i + 1L, places[i]));
        }
        return drivers;
    }

    @Test
    void finalsPlanFillsFromTheTopAndLowestFinalIsSmallest() {
        FinalsPlan plan = FinalsPlan.of(25, 3, 10, 0, false);

        assertThat(plan.blocks()).hasSize(3);
        assertThat(plan.blocks().get(0)).isEqualTo(new FinalsPlan.Block("A", 1, 10, 0));
        assertThat(plan.blocks().get(1)).isEqualTo(new FinalsPlan.Block("B", 11, 20, 0));
        assertThat(plan.blocks().get(2)).isEqualTo(new FinalsPlan.Block("C", 21, 25, 0));
    }

    @Test
    void finalsPlanDropsFinalsTheFieldIsTooSmallToFill() {
        FinalsPlan plan = FinalsPlan.of(12, 4, 10, 0, false);

        assertThat(plan.blocks()).extracting(FinalsPlan.Block::letter).containsExactly("A", "B");
        assertThat(plan.blockOf(12).letter()).isEqualTo("B");
        assertThat(plan.blockOf(99).letter()).isEqualTo("B");
    }

    @Test
    void finalsPlanKeepsBumpPlacesOnUpperFinalsOnly() {
        FinalsPlan plan = FinalsPlan.of(17, 2, 10, 2, false);

        assertThat(plan.blocks().get(0)).isEqualTo(new FinalsPlan.Block("A", 1, 8, 2));
        assertThat(plan.blocks().get(1)).isEqualTo(new FinalsPlan.Block("B", 9, 17, 0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void noRoundsToRunSettlesEveryRank() {
        List<PlacePredictor.Prediction> out = PlacePredictor.predict(
                field(3, List.of(1, 1), List.of(2, 2), List.of(3, 3)), 0, 0, null);

        assertThat(out).extracting(PlacePredictor.Prediction::bestRank).containsExactly(1, 2, 3);
        assertThat(out).extracting(PlacePredictor.Prediction::worstRank).containsExactly(1, 2, 3);
        assertThat(out).allMatch(PlacePredictor.Prediction::locked);
        assertThat(out.get(0).projectedFinal()).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void roundsToRunWidenTheRange() {
        // One round to run; a 1 and 2 behind a 1 cannot be caught by a driver on 4, but can by one on 2
        List<PlacePredictor.Prediction> out = PlacePredictor.predict(
                field(3, List.of(1), List.of(2), List.of(9)), 1, 0, null);

        assertThat(out.get(0).worstRank()).isEqualTo(2);
        assertThat(out.get(2).bestRank()).isEqualTo(3);
        assertThat(out.get(1).bestRank()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void bestXCountsOnlyTheBestRounds() {
        // Best 1 of 2 rounds, one run: a driver on a 1 keeps it, so 1st cannot be lost to a driver on a 2 + 3
        List<PlacePredictor.Prediction> out = PlacePredictor.predict(
                field(2, List.of(1), List.of(2)), 1, 1, null);

        assertThat(out.get(0).worstRank()).isEqualTo(2);
        assertThat(out.get(1).bestRank()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void projectedFinalAndLockFollowThePlan() {
        FinalsPlan plan = FinalsPlan.of(4, 2, 2, 0, false);
        List<PlacePredictor.Prediction> out = PlacePredictor.predict(
                field(4, List.of(1), List.of(2), List.of(3), List.of(4)), 0, 0, plan);

        assertThat(out).extracting(PlacePredictor.Prediction::projectedFinal).containsExactly("A", "A", "B", "B");
        assertThat(out).allMatch(PlacePredictor.Prediction::locked);
    }

    @Test
    @SuppressWarnings("unchecked")
    void bumpPlacesFlagDriversBelowTheTopFinal() {
        FinalsPlan plan = FinalsPlan.of(6, 2, 4, 1, false);
        List<PlacePredictor.Prediction> out = PlacePredictor.predict(
                field(6, List.of(1), List.of(2), List.of(3), List.of(4), List.of(5), List.of(6)), 0, 0, plan);

        assertThat(out.get(0).canBump()).isFalse();
        assertThat(out.get(5).canBump()).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void noBumpPlacesAboveMeansNoBump() {
        FinalsPlan plan = FinalsPlan.of(4, 2, 2, 0, false);
        List<PlacePredictor.Prediction> out = PlacePredictor.predict(
                field(4, List.of(1), List.of(2), List.of(3), List.of(4)), 0, 0, plan);

        assertThat(out).noneMatch(PlacePredictor.Prediction::canBump);
    }
}
