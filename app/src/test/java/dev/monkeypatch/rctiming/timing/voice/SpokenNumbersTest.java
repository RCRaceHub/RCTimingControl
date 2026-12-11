package dev.monkeypatch.rctiming.timing.voice;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpokenNumbersTest {

    @Test
    void durationSaysSecondsToATenth() {
        assertThat(SpokenNumbers.duration(12_340)).isEqualTo("12 point 3");
    }

    @Test
    void durationUnderASecondLeavesOutTheZero() {
        assertThat(SpokenNumbers.duration(800)).isEqualTo("point 8");
    }

    @Test
    void durationOverAMinuteSaysTheMinutes() {
        assertThat(SpokenNumbers.duration(72_340)).isEqualTo("1 minute 12 point 3");
        assertThat(SpokenNumbers.duration(125_000)).isEqualTo("2 minutes 5 point 0");
    }

    @Test
    void durationRoundsToTheNearestTenth() {
        assertThat(SpokenNumbers.duration(12_960)).isEqualTo("13 point 0");
    }

    @Test
    void placeUsesWordsUpToTwelfthThenSuffixes() {
        assertThat(SpokenNumbers.place(1)).isEqualTo("first");
        assertThat(SpokenNumbers.place(3)).isEqualTo("third");
        assertThat(SpokenNumbers.place(13)).isEqualTo("13th");
        assertThat(SpokenNumbers.place(21)).isEqualTo("21st");
        assertThat(SpokenNumbers.place(22)).isEqualTo("22nd");
    }
}
