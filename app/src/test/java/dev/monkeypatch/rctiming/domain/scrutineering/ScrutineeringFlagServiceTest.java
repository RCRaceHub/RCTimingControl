package dev.monkeypatch.rctiming.domain.scrutineering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceAuditLabels;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.resultsexport.FinishedRaceCorrected;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Deciding flags: a post-race flag voids a result only when confirmed, a recheck holds the car until cleared (#1161). */
class ScrutineeringFlagServiceTest {

    private final ScrutineeringFlagRepository flags = mock(ScrutineeringFlagRepository.class);
    private final ScrutineeringCheckService checks = mock(ScrutineeringCheckService.class);
    private final ScrutineeringHoldService holds = mock(ScrutineeringHoldService.class);
    private final EntryRepository entries = mock(EntryRepository.class);
    private final RaceRepository races = mock(RaceRepository.class);
    private final AuditService audit = mock(AuditService.class, RETURNS_DEEP_STUBS);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final RaceAuditLabels labels = mock(RaceAuditLabels.class);
    private final Actor actor = Actor.official(4L);

    private ScrutineeringFlagService service;

    @BeforeEach
    void setUp() {
        service = new ScrutineeringFlagService(flags, checks, holds, entries, races, audit, publisher, labels,
                Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC));
        when(flags.save(any(ScrutineeringFlag.class))).thenAnswer(i -> {
            ScrutineeringFlag f = i.getArgument(0);
            if (f.getId() == null) {
                f.setId(11L);
            }
            return f;
        });
    }

    @Test
    void confirmingAFailedPostRaceCheckVoidsTheResultByRebuildingIt() {
        ScrutineeringFlag flag = flag(ScrutineeringFlagKind.POST_RACE, ScrutineeringFlagStatus.OPEN, 7L);
        when(flags.getOrThrow(11L)).thenReturn(flag);
        when(races.getOrThrow(7L)).thenReturn(race(RaceStatus.FINISHED));

        service.confirm(actor, 11L, "  under weight  ");

        assertThat(flag.getStatus()).isEqualTo(ScrutineeringFlagStatus.CONFIRMED);
        assertThat(flag.getResolvedBy()).isEqualTo(4L);
        assertThat(flag.getResolutionNote()).isEqualTo("under weight");
        verify(publisher).publishEvent(new FinishedRaceCorrected(7L));
    }

    @Test
    void aFlagThatIsNotAnOpenPostRaceFlagCannotBeConfirmed() {
        ScrutineeringFlag recheck = flag(ScrutineeringFlagKind.RECHECK, ScrutineeringFlagStatus.OPEN, null);
        ScrutineeringFlag decided = flag(ScrutineeringFlagKind.POST_RACE, ScrutineeringFlagStatus.DISMISSED, 7L);
        when(flags.getOrThrow(11L)).thenReturn(recheck);
        when(flags.getOrThrow(12L)).thenReturn(decided);

        assertThatThrownBy(() -> service.confirm(actor, 11L, null)).isInstanceOf(StateConflictException.class);
        assertThatThrownBy(() -> service.confirm(actor, 12L, null)).isInstanceOf(StateConflictException.class);
        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void dismissingAConfirmedFlagGivesTheResultBack() {
        ScrutineeringFlag flag = flag(ScrutineeringFlagKind.POST_RACE, ScrutineeringFlagStatus.CONFIRMED, 7L);
        when(flags.getOrThrow(11L)).thenReturn(flag);

        service.dismiss(actor, 11L, "re-weighed fine");

        assertThat(flag.getStatus()).isEqualTo(ScrutineeringFlagStatus.DISMISSED);
        verify(publisher).publishEvent(new FinishedRaceCorrected(7L));
    }

    @Test
    void dismissingAnOpenPostRaceFlagLeavesTheResultAlone() {
        ScrutineeringFlag flag = flag(ScrutineeringFlagKind.POST_RACE, ScrutineeringFlagStatus.OPEN, 7L);
        when(flags.getOrThrow(11L)).thenReturn(flag);

        service.dismiss(actor, 11L, null);

        verify(publisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void aRecheckHoldsTheCarsGridRacesAndIsOnlyRaisedOnce() {
        Entry entry = new Entry();
        entry.setId(3L);
        entry.setEventId(5L);
        when(entries.getOrThrow(3L)).thenReturn(entry);
        when(checks.collects(entry)).thenReturn(true);
        when(flags.findOpen(3L, ScrutineeringFlagKind.RECHECK, null)).thenReturn(java.util.Optional.empty());

        ScrutineeringFlag raised = service.raiseRecheck(actor, 3L, "check the motor");

        assertThat(raised.getKind()).isEqualTo(ScrutineeringFlagKind.RECHECK);
        assertThat(raised.getReason()).isEqualTo("check the motor");
        verify(holds).holdGridRacesOf(3L);

        when(flags.findOpen(3L, ScrutineeringFlagKind.RECHECK, null)).thenReturn(java.util.Optional.of(raised));
        assertThat(service.raiseRecheck(actor, 3L, "again")).isSameAs(raised);
    }

    @Test
    void clearingARecheckReleasesTheHold() {
        ScrutineeringFlag flag = flag(ScrutineeringFlagKind.RECHECK, ScrutineeringFlagStatus.OPEN, null);
        when(flags.getOrThrow(11L)).thenReturn(flag);

        service.clear(actor, 11L, null);

        assertThat(flag.getStatus()).isEqualTo(ScrutineeringFlagStatus.CLEARED);
        verify(holds).releaseGridRacesOf(3L);
    }

    private static ScrutineeringFlag flag(ScrutineeringFlagKind kind, ScrutineeringFlagStatus status, Long raceId) {
        ScrutineeringFlag f = new ScrutineeringFlag();
        f.setId(11L);
        f.setEventId(5L);
        f.setEntryId(3L);
        f.setRaceId(raceId);
        f.setKind(kind);
        f.setStatus(status);
        return f;
    }

    private static Race race(RaceStatus status) {
        Race race = new Race();
        race.setId(7L);
        race.setStatus(status);
        return race;
    }
}
