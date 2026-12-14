package dev.monkeypatch.rctiming.domain.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations.Entry;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpokenAbbreviationsServiceTest {

    @Test
    void cleanTrimsDropsBlankRowsAndKeepsTheFirstOfADuplicate() {
        List<Entry> kept = SpokenAbbreviationsService.clean(List.of(
                new Entry(" 2WD ", " two wheel drive "),
                new Entry("", ""),
                new Entry("2wd", "second")));

        assertThat(kept).containsExactly(new Entry("2WD", "two wheel drive"));
    }

    @Test
    void cleanRefusesARowWithOnlyOneHalf() {
        assertThatThrownBy(() -> SpokenAbbreviationsService.clean(List.of(new Entry("2WD", " "))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cleanRefusesAVeryLongText() {
        assertThatThrownBy(() -> SpokenAbbreviationsService.clean(List.of(new Entry("x".repeat(61), "y"))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
