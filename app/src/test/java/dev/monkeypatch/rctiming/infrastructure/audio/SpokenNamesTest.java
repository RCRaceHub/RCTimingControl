package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings.NameStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SpokenNamesTest {

    private static final List<String> HEAT = List.of("Alex Rowe", "Sam Lee", "Zoe Hart");

    @Test
    void fullNameIsTheSpokenNameAsIs() {
        assertThat(SpokenNames.name(NameStyle.FULL, "Alex Rowe", HEAT)).isEqualTo("Alex Rowe");
    }

    @Test
    void firstNameIsTheFirstWord() {
        assertThat(SpokenNames.name(NameStyle.FIRST, "Alex Rowe", HEAT)).isEqualTo("Alex");
    }

    @Test
    void firstNamesSharedInAHeatGetTheSurnameInitial() {
        List<String> twoSams = List.of("Sam Lee", "sam Park", "Zoe Hart");

        assertThat(SpokenNames.name(NameStyle.FIRST, "Sam Lee", twoSams)).isEqualTo("Sam L");
        assertThat(SpokenNames.name(NameStyle.FIRST, "sam Park", twoSams)).isEqualTo("sam P");
        assertThat(SpokenNames.name(NameStyle.FIRST, "Zoe Hart", twoSams)).isEqualTo("Zoe");
    }

    @Test
    void aSingleWordNameStaysWholeEvenWhenShared() {
        assertThat(SpokenNames.name(NameStyle.FIRST, "Zoe", List.of("Zoe", "Zoe"))).isEqualTo("Zoe");
    }

    @Test
    void numberAndNoneStyleGiveNoName() {
        assertThat(SpokenNames.name(NameStyle.NUMBER, "Alex Rowe", HEAT)).isEmpty();
        assertThat(SpokenNames.name(NameStyle.NONE, "Alex Rowe", HEAT)).isEmpty();
    }

    @Test
    void numberedCallSaysCarAndNameOrJustTheCar() {
        assertThat(SpokenNames.numberedCall(NameStyle.FULL, "3", "Alex Rowe", HEAT)).isEqualTo("Car 3, Alex Rowe.");
        assertThat(SpokenNames.numberedCall(NameStyle.FIRST, "3", "Alex Rowe", HEAT)).isEqualTo("Car 3, Alex.");
        assertThat(SpokenNames.numberedCall(NameStyle.NUMBER, "3", "Alex Rowe", HEAT)).isEqualTo("Car 3.");
    }

    @Test
    void numberedCallFallsBackToTheFirstNameForACarWithNoNumber() {
        assertThat(SpokenNames.numberedCall(NameStyle.NUMBER, null, "Alex Rowe", HEAT)).isEqualTo("Alex.");
        assertThat(SpokenNames.numberedCall(NameStyle.FULL, null, "Alex Rowe", HEAT)).isEqualTo("Alex Rowe.");
    }
}
