package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.dayplan.DaySpan;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettings;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpanHandoverTest {

    private final DaySpanRepository spans = mock(DaySpanRepository.class);
    private final ExperimentalSettingsService experimental = mock(ExperimentalSettingsService.class);
    private final AutoFinalsSeedingService seeding = mock(AutoFinalsSeedingService.class);
    private final FinalsLineupService lineup = mock(FinalsLineupService.class);
    private final SpanHandover handover = new SpanHandover(spans, experimental, seeding, lineup);

    @BeforeEach
    void setUp() {
        when(experimental.get()).thenReturn(new ExperimentalSettings(true));
    }

    private DaySpan span(long id, SpanType type, String name, boolean autoAdvance) {
        DaySpan span = new DaySpan();
        span.setId(id);
        span.setSpanType(type);
        span.setName(name);
        span.setAutoAdvance(autoAdvance);
        when(spans.findById(id)).thenReturn(Optional.of(span));
        return span;
    }

    @Test
    void holdsWhenTheFinishedSpanWaitsForConfirmation() {
        span(1, SpanType.QUALIFYING, "Qualifying", false);
        span(2, SpanType.FINALS, "Finals", true);

        assertThat(handover.holdBetween(1L, 2L)).contains(new SpanHandover.Hold("Finals"));
    }

    @Test
    void carriesOnWhenTheFinishedSpanAdvancesByItself() {
        span(1, SpanType.QUALIFYING, "Qualifying", true);
        span(2, SpanType.FINALS, "Finals", false);

        assertThat(handover.holdBetween(1L, 2L)).isEmpty();
    }

    @Test
    void doesNotHoldInsideOneSpanOrWithoutAPlan() {
        span(1, SpanType.QUALIFYING, "Qualifying", false);

        assertThat(handover.holdBetween(1L, 1L)).isEmpty();
        assertThat(handover.holdBetween(null, 1L)).isEmpty();
        assertThat(handover.holdBetween(1L, null)).isEmpty();
    }

    @Test
    void doesNothingWhileTheExperimentalSwitchIsOff() {
        when(experimental.get()).thenReturn(ExperimentalSettings.defaults());
        span(1, SpanType.QUALIFYING, "Qualifying", false);
        span(2, SpanType.FINALS, "Finals", false);

        assertThat(handover.holdBetween(1L, 2L)).isEmpty();
        assertThat(handover.planDriven(1L, 2L)).isFalse();
    }

    @Test
    void isOnlyPlanDrivenWhenBothRacesHaveASpan() {
        assertThat(handover.planDriven(1L, 2L)).isTrue();
        assertThat(handover.planDriven(null, 2L)).isFalse();
        assertThat(handover.planDriven(1L, null)).isFalse();
    }

    @Test
    void seedsTheFinalsAndConfirmsThemWhenTheSpanCarriesOn() {
        when(seeding.reseedAll(any(), eq(9L), any()))
                .thenReturn(new AutoFinalsSeedingService.CalculateAllResult(List.of(1L), Map.of()));

        handover.seedFinals(9L, true);

        verify(lineup).confirm(any(), eq(9L));
    }

    @Test
    void seedsButLeavesTheLineupsToTheDirectorWhenTheSpanWaits() {
        when(seeding.reseedAll(any(), eq(9L), any()))
                .thenReturn(new AutoFinalsSeedingService.CalculateAllResult(List.of(1L), Map.of()));

        handover.seedFinals(9L, false);

        verify(lineup, never()).confirm(any(), any());
    }

    @Test
    void aFailureToSeedNeverEscapes() {
        when(seeding.reseedAll(any(), eq(9L), any())).thenThrow(new IllegalStateException("boom"));

        handover.seedFinals(9L, true);

        verify(lineup, never()).confirm(any(), any());
    }

    @Test
    void namesAnUnnamedSpanByItsType() {
        span(1, SpanType.QUALIFYING, "Qualifying", false);
        span(2, SpanType.SEEDED_PRACTICE, null, true);

        assertThat(handover.holdBetween(1L, 2L)).contains(new SpanHandover.Hold("seeded practice"));
    }
}
