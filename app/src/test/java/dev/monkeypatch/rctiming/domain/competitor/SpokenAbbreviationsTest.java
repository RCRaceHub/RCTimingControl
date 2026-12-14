package dev.monkeypatch.rctiming.domain.competitor;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpokenAbbreviationsTest {

    @Test
    void twoWheelDriveIsSpelledOut() {
        assertThat(SpokenAbbreviations.expand("2WD Buggy")).isEqualTo("two wheel drive Buggy");
        assertThat(SpokenAbbreviations.expand("Next up, 2wd buggy, race 3")).isEqualTo("Next up, two wheel drive buggy, race 3");
    }

    @Test
    void fourWheelDriveAndSpacedFormsAreSpelledOut() {
        assertThat(SpokenAbbreviations.expand("4WD Truggy")).isEqualTo("four wheel drive Truggy");
        assertThat(SpokenAbbreviations.expand("4 WD")).isEqualTo("four wheel drive");
    }

    @Test
    void scalesAndMotorTurnsAreSpelledOut() {
        assertThat(SpokenAbbreviations.expand("1/10 Stock 17.5T")).isEqualTo("one tenth Stock 17.5 turn");
        assertThat(SpokenAbbreviations.expand("1/8th SCT")).isEqualTo("one eighth short course truck");
    }

    @Test
    void longerWordsAndNumbersAreLeftAlone() {
        assertThat(SpokenAbbreviations.expand("12WD 2WDX Lap 2 Water")).isEqualTo("12WD 2WDX Lap 2 Water");
    }

    @Test
    void expandingTwiceChangesNothingMore() {
        String once = SpokenAbbreviations.expand("2WD Buggy A Final");
        assertThat(SpokenAbbreviations.expand(once)).isEqualTo(once);
    }

    @Test
    void theClubsOwnListReplacesTheBuiltInOne() {
        try {
            SpokenAbbreviations.use(java.util.List.of(new SpokenAbbreviations.Entry("Mod", "modified")));
            assertThat(SpokenAbbreviations.expand("2WD Mod")).isEqualTo("2WD modified");
        } finally {
            SpokenAbbreviations.use(SpokenAbbreviations.DEFAULTS);
        }
    }

    @Test
    void oneNameIsReadOnceSoAReplacementIsNotExpandedAgain() {
        try {
            SpokenAbbreviations.use(java.util.List.of(new SpokenAbbreviations.Entry("A", "B"),
                    new SpokenAbbreviations.Entry("B", "C")));
            assertThat(SpokenAbbreviations.expand("A B")).isEqualTo("B C");
        } finally {
            SpokenAbbreviations.use(SpokenAbbreviations.DEFAULTS);
        }
    }

    @Test
    void nullAndBlankComeBackUnchanged() {
        assertThat(SpokenAbbreviations.expand(null)).isNull();
        assertThat(SpokenAbbreviations.expand(" ")).isEqualTo(" ");
    }
}
