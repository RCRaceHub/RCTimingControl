package dev.monkeypatch.rctiming.domain.format;

import dev.monkeypatch.rctiming.domain.scoring.RaceScoringConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

/** A format's rounds of finals are checked before it is saved (#865). */
class FinalsRoundsValidationTest {

    private final RaceFormatService service = mock(RaceFormatService.class, CALLS_REAL_METHODS);

    private static BumpUpConfig config(int rounds, int counted) {
        return new BumpUpConfig(3, 5, 2, 10, 2, StartType.GRID, StartType.GRID, QualifyingType.FTQ, 0, 5,
                rounds, counted);
    }

    @Test
    void acceptsRoundsInRange() {
        assertThatCode(() -> service.requireValid(config(0, 0))).doesNotThrowAnyException();
        assertThatCode(() -> service.requireValid(config(10, 10))).doesNotThrowAnyException();
    }

    @Test
    void refusesTooManyRoundsAndCountingMoreThanAreRun() {
        assertThatThrownBy(() -> service.requireValid(config(11, 0))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.requireValid(config(-1, 0))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.requireValid(config(2, 3))).isInstanceOf(IllegalArgumentException.class);
    }

    private static BumpUpConfig withLegs(int rounds, int legs, int legsCounted) {
        return new BumpUpConfig(3, 5, 2, 10, 2, StartType.GRID, StartType.GRID, QualifyingType.FTQ, 0, 5,
                rounds, 0, false, false, legs, legsCounted, false, false, false, null, null);
    }

    @Test
    void acceptsAFinalLegsAndRefusesBadOnesOrLegsWithRoundsOfFinals() {
        assertThatCode(() -> service.requireValid(withLegs(1, 3, 2))).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.requireValid(withLegs(1, 11, 0))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.requireValid(withLegs(1, 2, 3))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.requireValid(withLegs(2, 3, 0))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aScoringSystemWithFinalLegsNeverTakesAwayRoundsOfFinals() {
        RaceScoringConfig threeLegs = new RaceScoringConfig.Brca(2, true, 390, 3, 2, 10, true, true, false, false);

        BumpUpConfig rounds = config(2, 2).withScoring(threeLegs, 1L);
        BumpUpConfig once = config(1, 0).withScoring(threeLegs, 1L);

        assertThat(rounds.finalsRounds()).isEqualTo(2);
        assertThat(rounds.finalLegs()).isZero();
        assertThat(once.finalLegs()).isEqualTo(3);
    }
}
