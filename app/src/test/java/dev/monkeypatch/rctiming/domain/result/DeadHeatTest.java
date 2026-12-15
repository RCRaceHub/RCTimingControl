package dev.monkeypatch.rctiming.domain.result;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Cars share a place only on the same laps and the same time, and only once they have crossed the line. */
class DeadHeatTest {

    @Test
    void sameLapsAndSameTimeShare() {
        assertThat(DeadHeat.shares(5, 120_340, 5, 120_340)).isTrue();
    }

    @Test
    void aDifferentTimeOrDifferentLapsDoNotShare() {
        assertThat(DeadHeat.shares(5, 120_340, 5, 120_350)).isFalse();
        assertThat(DeadHeat.shares(5, 120_340, 4, 120_340)).isFalse();
    }

    @Test
    void carsThatHaveNotCrossedNeverShare() {
        assertThat(DeadHeat.shares(0, 0, 0, 0)).isFalse();
        assertThat(DeadHeat.shares(3, -1, 3, -1)).isFalse();
        // The guard is on this car's own time
        assertThat(DeadHeat.shares(3, 100, 3, 0)).isFalse();
        assertThat(DeadHeat.shares(3, 0, 3, 100)).isFalse();
    }
}
