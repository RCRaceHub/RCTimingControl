package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.dayplan.HeatOrdering.Slot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The order of several groups' heats in one round (#872). */
class HeatOrderingTest {

    @Test
    void sequentialRunsOneGroupAfterTheOther() {
        assertThat(HeatOrdering.order(List.of(2, 1), false))
                .containsExactly(new Slot(0, 1), new Slot(0, 2), new Slot(1, 1));
    }

    @Test
    void interlacedSpreadsTheSmallerGroupThroughTheRound() {
        assertThat(HeatOrdering.order(List.of(3, 1), true)).containsExactly(
                new Slot(0, 1), new Slot(0, 2), new Slot(1, 1), new Slot(0, 3));
    }

    @Test
    void interlacedAlternatesEqualGroups() {
        assertThat(HeatOrdering.order(List.of(2, 2), true)).containsExactly(
                new Slot(0, 1), new Slot(1, 1), new Slot(0, 2), new Slot(1, 2));
    }

    @Test
    void aGroupWithNoHeatsAndAnEmptyListAreHandled() {
        assertThat(HeatOrdering.order(List.of(0, 2), true)).containsExactly(new Slot(1, 1), new Slot(1, 2));
        assertThat(HeatOrdering.order(List.of(), true)).isEmpty();
    }
}
