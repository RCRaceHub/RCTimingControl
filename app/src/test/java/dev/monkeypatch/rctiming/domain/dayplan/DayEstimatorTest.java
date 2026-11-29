package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.dayplan.DayEstimator.DayEstimate;
import dev.monkeypatch.rctiming.domain.dayplan.DayEstimator.Fit;
import dev.monkeypatch.rctiming.domain.dayplan.DayEstimator.GroupLoad;
import dev.monkeypatch.rctiming.domain.dayplan.DayEstimator.SpanInput;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Windows, stretch and shrink, and the estimated end of a day (#880). */
class DayEstimatorTest {

    @Test
    void aSpanWithNoGroupsLastsItsWindow() {
        DayEstimate day = DayEstimator.estimate(540, List.of(
                new SpanInput(SpanType.FREE_PRACTICE, 30, 120, List.of()),
                new SpanInput(SpanType.BREAK, 35, 120, List.of())));

        assertThat(day.spans().get(0).start()).isEqualTo(540);
        assertThat(day.spans().get(1).start()).isEqualTo(570);
        assertThat(day.endMinute()).isEqualTo(605);
        assertThat(day.spans().get(0).fit()).isEqualTo(Fit.EXACT);
    }

    @Test
    void contentsLongerThanTheWindowStretchItAndShiftLaterSpans() {
        // 10 heats of 6 minutes with 9 gaps of 2 minutes = 78 minutes against a 60 minute window
        DayEstimate day = DayEstimator.estimate(600, List.of(
                new SpanInput(SpanType.QUALIFYING, 60, 120, List.of(new GroupLoad(10, 6))),
                new SpanInput(SpanType.BREAK, 30, 120, List.of())));

        var qualifying = day.spans().get(0);
        assertThat(qualifying.contentsMinutes()).isEqualTo(78);
        assertThat(qualifying.fit()).isEqualTo(Fit.STRETCHED);
        assertThat(qualifying.spareMinutes()).isEqualTo(-18);
        assertThat(qualifying.windowEnd()).isEqualTo(660);
        assertThat(qualifying.end()).isEqualTo(678);
        assertThat(day.spans().get(1).start()).isEqualTo(678);
        assertThat(day.endMinute()).isEqualTo(708);
    }

    @Test
    void contentsShorterThanTheWindowShrinkItAndReportTheSpare() {
        DayEstimate day = DayEstimator.estimate(0, List.of(
                new SpanInput(SpanType.FINALS, 150, 120,
                        List.of(new GroupLoad(3, 6), new GroupLoad(2, 8)))));

        var finals = day.spans().get(0);
        assertThat(finals.contentsMinutes()).isEqualTo(34 + 8);
        assertThat(finals.fit()).isEqualTo(Fit.SHRUNK);
        assertThat(finals.spareMinutes()).isEqualTo(150 - 42);
        assertThat(day.endMinute()).isEqualTo(42);
    }

    @Test
    void anEmptyDayEndsWhereItStarted() {
        assertThat(DayEstimator.estimate(540, List.of()).endMinute()).isEqualTo(540);
    }
}
