package dev.monkeypatch.rctiming.domain.championship;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The best-X-from-Y rule is checked on the server, not only in the admin form. */
class BestXFromYValidationTest {

    @Test
    void acceptsBothNumbersOrNeither() {
        assertThatCode(() -> ChampionshipService.requireBestXFromY(null, null)).doesNotThrowAnyException();
        assertThatCode(() -> ChampionshipService.requireBestXFromY(3, 5)).doesNotThrowAnyException();
        assertThatCode(() -> ChampionshipService.requireBestXFromY(5, 5)).doesNotThrowAnyException();
    }

    @Test
    void refusesOnlyOneNumber() {
        assertThatThrownBy(() -> ChampionshipService.requireBestXFromY(3, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChampionshipService.requireBestXFromY(null, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesCountingMoreRoundsThanThereAre() {
        assertThatThrownBy(() -> ChampionshipService.requireBestXFromY(6, 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot exceed");
    }
}
