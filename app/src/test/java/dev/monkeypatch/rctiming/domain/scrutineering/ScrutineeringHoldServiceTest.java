package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException;
import dev.monkeypatch.rctiming.domain.event.ScrutineeringMode;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The hold flag: set on the grid call, refuses a start, clears on checks or an audited release (#1156). */
class ScrutineeringHoldServiceTest {

    private final RaceRepository races = mock(RaceRepository.class);
    private final RoundRepository rounds = mock(RoundRepository.class);
    private final RaceEntryRepository raceEntries = mock(RaceEntryRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final ScrutineeringCheckService checks = mock(ScrutineeringCheckService.class);
    private final ExperimentalSettingsService experiments = mock(ExperimentalSettingsService.class);
    private final AuditService audit = mock(AuditService.class, RETURNS_DEEP_STUBS);
    private final ScrutineeringFlagRepository flags = mock(ScrutineeringFlagRepository.class);
    private final Actor actor = Actor.official(1L);

    private ScrutineeringHoldService service;
    private Race race;
    private Event event;

    @BeforeEach
    void setUp() {
        service = new ScrutineeringHoldService(races, rounds, raceEntries, events, checks, experiments, audit, flags);
        race = new Race();
        race.setId(7L);
        race.setRoundId(3L);
        race.setStatus(dev.monkeypatch.rctiming.domain.race.RaceStatus.GRID);
        Round round = new Round();
        round.setEventId(5L);
        round.setType(dev.monkeypatch.rctiming.domain.race.RoundType.QUALIFIER);
        event = new Event();
        event.setId(5L);
        event.setName("Club day");
        event.setScrutineeringMode(ScrutineeringMode.HOLD);
        when(races.getOrThrow(7L)).thenReturn(race);
        when(rounds.getOrThrow(3L)).thenReturn(round);
        when(events.getOrThrow(5L)).thenReturn(event);
        when(experiments.isOn("scrutineering")).thenReturn(true);
        RaceEntry a = raceEntry(11L, false);
        RaceEntry b = raceEntry(12L, false);
        RaceEntry gone = raceEntry(13L, true);
        when(raceEntries.findByRaceIdOrderByGridPosition(7L)).thenReturn(List.of(a, b, gone));
        when(checks.isClearedOrUnchecklisted(any(), any())).thenReturn(true);
    }

    @Test
    void theGridCallSetsTheHoldWhenSomeoneIsUnchecked() {
        when(checks.isClearedOrUnchecklisted(12L, 7L)).thenReturn(false);

        service.applyOnGrid(race);

        assertThat(race.isScrutineeringHold()).isTrue();
        assertThatThrownBy(() -> service.requireNotHeld(race)).isInstanceOf(IllegalStateTransitionException.class);
    }

    @Test
    void aDriverFlaggedForARecheckHoldsTheHeatEvenWithEveryCheckPassed() {
        when(flags.findOpenRecheckEntryIds(5L)).thenReturn(List.of(12L));

        service.applyOnGrid(race);

        assertThat(race.isScrutineeringHold()).isTrue();
        assertThat(service.uncleared(race)).containsExactly(12L);
    }

    @Test
    void restartingARaceDismissesItsPostRaceFlags() {
        java.time.Instant at = java.time.Instant.parse("2026-12-25T12:00:00Z");

        service.onRestart(7L, at);

        verify(flags).dismissPostRaceFlags(7L, "Race restarted", at);
    }

    @Test
    void aPracticeHeatIsNeverHeld() {
        rounds.getOrThrow(3L).setType(dev.monkeypatch.rctiming.domain.race.RoundType.PRACTICE);
        when(checks.isClearedOrUnchecklisted(12L, 7L)).thenReturn(false);

        service.applyOnGrid(race);

        assertThat(race.isScrutineeringHold()).isFalse();
        service.requireNotHeld(race);
    }

    @Test
    void aDriverWhoWillNotStartNeverHoldsTheHeat() {
        when(checks.isClearedOrUnchecklisted(13L, 7L)).thenReturn(false);

        service.applyOnGrid(race);

        assertThat(race.isScrutineeringHold()).isFalse();
    }

    @Test
    void anEventThatOnlyRecordsNeverHolds() {
        event.setScrutineeringMode(ScrutineeringMode.RECORD);
        when(checks.isClearedOrUnchecklisted(12L, 7L)).thenReturn(false);

        service.applyOnGrid(race);

        assertThat(race.isScrutineeringHold()).isFalse();
    }

    @Test
    void aFlagLeftOverIsIgnoredOnceTheSwitchIsOff() {
        race.setScrutineeringHold(true);
        when(experiments.isOn("scrutineering")).thenReturn(false);

        service.requireNotHeld(race);
    }

    @Test
    void releasingWithUncheckedDriversNeedsAReason() {
        race.setScrutineeringHold(true);
        when(checks.isClearedOrUnchecklisted(12L, 7L)).thenReturn(false);

        assertThatThrownBy(() -> service.release(actor, 7L, "  ")).isInstanceOf(StateConflictException.class);
        assertThat(race.isScrutineeringHold()).isTrue();

        service.release(actor, 7L, "Scrutineer is on the way, checked by eye");

        assertThat(race.isScrutineeringHold()).isFalse();
        verify(audit).entry(actor, "SCRUTINEERING_HOLD_OVERRIDDEN");
    }

    @Test
    void theLastCheckLiftsTheHoldByItself() {
        race.setScrutineeringHold(true);

        service.releaseIfCleared(7L);

        assertThat(race.isScrutineeringHold()).isFalse();
    }

    private static RaceEntry raceEntry(long entryId, boolean dns) {
        RaceEntry raceEntry = new RaceEntry();
        raceEntry.setEntryId(entryId);
        raceEntry.setDns(dns);
        return raceEntry;
    }
}
