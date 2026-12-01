package dev.monkeypatch.rctiming.domain.format;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A format's own numbers are range-checked before it is saved, whichever client sends it. */
class RaceFormatLimitsTest {

    private static TimedRaceConfig timed(int minutes, int stagger) {
        return new TimedRaceConfig(minutes, StartType.GRID, QualifyingType.FTQ, 0, stagger);
    }

    private static BumpUpConfig bumpUp(int heatMinutes, int grid, int bump) {
        return new BumpUpConfig(3, heatMinutes, 2, grid, bump, StartType.GRID, StartType.GRID, QualifyingType.FTQ, 0, 5);
    }

    private static PointsFinalsConfig points(int heatMinutes, int finalMinutes) {
        return new PointsFinalsConfig(3, 3, finalMinutes, heatMinutes, StartType.GRID, StartType.GRID,
                QualifyingType.FTQ, 0, 5);
    }

    private static ShikabaneConfig shikabane(int minutes, int laps, int mains, int grid, int promotion) {
        return new ShikabaneConfig(minutes, StartType.GRID, 5, 3, 1, laps, mains, grid, promotion, false);
    }

    @Test
    void acceptsSensibleFormats() {
        assertThatCode(() -> RaceFormatLimits.check(timed(5, 5))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(bumpUp(5, 10, 3))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(points(5, 5))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(shikabane(5, 0, 0, 8, 1))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(shikabane(0, 10, 3, 8, 1))).doesNotThrowAnyException();
    }

    @Test
    void acceptsTheEdgesOfEachRange() {
        assertThatCode(() -> RaceFormatLimits.check(timed(1, 0))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(timed(1440, 600))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(bumpUp(5, 64, 64))).doesNotThrowAnyException();
        assertThatCode(() -> RaceFormatLimits.check(shikabane(5, 1000, 26, 64, 64))).doesNotThrowAnyException();
        assertThatThrownBy(() -> RaceFormatLimits.check(timed(5, 601)))
                .hasMessage("The stagger interval in seconds must be from 0 to 600");
    }

    @Test
    void refusesZeroOrNegativeLengthsAndStagger() {
        assertThatThrownBy(() -> RaceFormatLimits.check(timed(0, 5))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(timed(5, -1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(timed(1441, 5))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(points(0, 5))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(points(5, -5))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesABumpUpGridOrBumpOutOfRange() {
        assertThatThrownBy(() -> RaceFormatLimits.check(bumpUp(5, 0, 0))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(bumpUp(5, 10, 11))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(bumpUp(0, 10, 3))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAShikabaneHeatWithNoEndOrMainsOutOfRange() {
        assertThatThrownBy(() -> RaceFormatLimits.check(shikabane(0, 0, 0, 8, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(shikabane(5, 0, 27, 8, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(shikabane(5, 0, 3, 0, 0)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RaceFormatLimits.check(shikabane(5, 0, 3, 8, 9)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
