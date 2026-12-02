package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ManualLapServiceTest {

    private final RaceRepository raceRepository = mock(RaceRepository.class);
    private final LapTimingService lapTimingService = mock(LapTimingService.class);
    private final AuditService audit = mock(AuditService.class, RETURNS_DEEP_STUBS);
    private final Race race = mock(Race.class);
    private ManualLapService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
        service = new ManualLapService(raceRepository, lapTimingService, audit, Runnable::run, clock);
        when(raceRepository.getOrThrow(7L)).thenReturn(race);
        when(race.getStatus()).thenReturn(RaceStatus.RUNNING);
        when(lapTimingService.hasEntry(7L, 1L)).thenReturn(true);
        when(lapTimingService.peek(7L)).thenReturn(Optional.of(new LiveRaceState()));
    }

    private static LiveRaceState.ManualTap tap(LiveRaceState.ManualOutcome outcome) {
        return new LiveRaceState.ManualTap(1L, 1L, 1L, outcome, false, 3);
    }

    @Test
    void countingALapOfARunningRaceIsPassedToTimingAndAudited() {
        when(lapTimingService.countManualLap(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(1L), anyLong()))
                .thenReturn(Optional.of(tap(LiveRaceState.ManualOutcome.COUNTED)));

        ManualLapService.Tap result = service.count(7L, 1L, 5L);

        assertThat(result.tap().outcome()).isEqualTo(LiveRaceState.ManualOutcome.COUNTED);
        verify(audit).entry(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("MANUAL_LAP_COUNTED"));
    }

    @Test
    void aDuplicateTapIsNotAudited() {
        when(lapTimingService.countManualLap(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(1L), anyLong()))
                .thenReturn(Optional.of(tap(LiveRaceState.ManualOutcome.DUPLICATE)));

        assertThat(service.count(7L, 1L, 5L).tap().outcome()).isEqualTo(LiveRaceState.ManualOutcome.DUPLICATE);
        verify(audit, never()).entry(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aRaceThatIsNotRunningRefusesTheTap() {
        when(race.getStatus()).thenReturn(RaceStatus.FINISHED);

        assertThatThrownBy(() -> service.count(7L, 1L, 5L)).isInstanceOf(IllegalStateTransitionException.class);
        verify(lapTimingService, never()).countManualLap(anyLong(), anyLong(), anyLong());
    }

    @Test
    void aCarThatIsNotInTheRaceIsNotFound() {
        assertThatThrownBy(() -> service.count(7L, 99L, 5L)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void undoWithNothingToTakeBackIsRefused() {
        when(lapTimingService.undoManualLap(7L, null)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.undo(7L, null, 5L)).isInstanceOf(IllegalStateTransitionException.class);
    }
}
