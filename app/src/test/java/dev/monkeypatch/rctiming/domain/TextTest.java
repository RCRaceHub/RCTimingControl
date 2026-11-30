package dev.monkeypatch.rctiming.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextTest {

    @Test
    void blankToNullTurnsBlankIntoNullAndStripsTheRest() {
        assertThat(Text.blankToNull(null)).isNull();
        assertThat(Text.blankToNull("  \t ")).isNull();
        assertThat(Text.blankToNull("  Alex ")).isEqualTo("Alex");
    }

    @Test
    void requireNameStripsAndKeepsAnAllowedName() {
        assertThat(Text.requireName("  Club night ", 20, "bad")).isEqualTo("Club night");
        assertThat(Text.requireName("12345", 5, "bad")).isEqualTo("12345");
    }

    @Test
    void requireNameRefusesBlankNullAndTooLongNamesWithTheCallersMessage() {
        assertThatThrownBy(() -> Text.requireName(null, 5, "needs a name"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("needs a name");
        assertThatThrownBy(() -> Text.requireName("   ", 5, "needs a name"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Text.requireName("sixsix", 5, "needs a name"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
