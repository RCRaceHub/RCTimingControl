package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceAuditLabels;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.transponder.SwapResult;
import dev.monkeypatch.rctiming.domain.transponder.TransponderSlot;
import dev.monkeypatch.rctiming.domain.transponder.TransponderSwapService;
import dev.monkeypatch.rctiming.timing.LapPassingEvent;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import dev.monkeypatch.rctiming.timing.UnknownTransponderLinkAudit;
import dev.monkeypatch.rctiming.timing.UnknownTransponderLinkAuditRepository;
import dev.monkeypatch.rctiming.timing.dto.WrongHeatDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransponderLinkServiceTest {

    @Mock RaceRepository raceRepository;
    @Mock RaceEntryRepository raceEntryRepository;
    @Mock LapTimingService lapTimingService;
    @Mock UnknownTransponderLinkAuditRepository linkAuditRepository;
    @Mock(answer = Answers.RETURNS_DEEP_STUBS) AuditService audit;
    @Mock RaceAuditLabels labels;
    @Mock EntryRepository entryRepository;
    @Mock TransponderSwapService swapService;

    private TransponderLinkService service() {
        return new TransponderLinkService(raceRepository, raceEntryRepository, lapTimingService, linkAuditRepository,
                audit, labels, entryRepository, swapService);
    }

    @Test
    void link_recordsItThenCreditsThePassingsCountedBeforehand() {
        runningRaceWithEntry11(new LiveRaceState());
        when(lapTimingService.countPassingsForTransponder(7L, "1234567")).thenReturn(4);

        int lapsCredited = service().link(7L, "1234567", 11L, 3L);

        assertThat(lapsCredited).isEqualTo(3);
        ArgumentCaptor<UnknownTransponderLinkAudit> row = ArgumentCaptor.forClass(UnknownTransponderLinkAudit.class);
        InOrder order = inOrder(lapTimingService, linkAuditRepository);
        order.verify(lapTimingService).countPassingsForTransponder(7L, "1234567");
        order.verify(linkAuditRepository).save(row.capture());
        order.verify(lapTimingService).linkTransponder(7L, "1234567", 11L);
        assertThat(row.getValue().getRaceId()).isEqualTo(7L);
        assertThat(row.getValue().getTransponderNumber()).isEqualTo("1234567");
        assertThat(row.getValue().getEntryId()).isEqualTo(11L);
        assertThat(row.getValue().getLinkedByUserId()).isEqualTo(3L);
        verify(audit).entry(Actor.official(3L), "UNKNOWN_TRANSPONDER_LINKED");
    }

    @Test
    void link_whenRecordingFails_doesNotLink() {
        runningRaceWithEntry11(new LiveRaceState());
        when(linkAuditRepository.save(any())).thenThrow(new IllegalStateException("disk full"));

        assertThatThrownBy(() -> service().link(7L, "1234567", 11L, 3L)).isInstanceOf(IllegalStateException.class);

        verify(lapTimingService, never()).linkTransponder(anyLong(), any(), anyLong());
    }

    @Test
    void link_inATransaction_changesTheLiveTimingOnlyOnceItCommits() {
        runningRaceWithEntry11(new LiveRaceState());
        TransactionSynchronizationManager.initSynchronization();
        try {
            service().link(7L, "1234567", 11L, 3L);
            verify(lapTimingService, never()).linkTransponder(anyLong(), any(), anyLong());

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(lapTimingService).linkTransponder(7L, "1234567", 11L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void link_inATransactionThatRollsBack_neverChangesTheLiveTiming() {
        runningRaceWithEntry11(new LiveRaceState());
        TransactionSynchronizationManager.initSynchronization();
        try {
            service().link(7L, "1234567", 11L, 3L);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        verify(lapTimingService, never()).linkTransponder(anyLong(), any(), anyLong());
    }

    @Test
    void link_inAFinishedRace_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.FINISHED));

        assertThatThrownBy(() -> service().link(7L, "1234567", 11L, 3L))
                .isInstanceOf(StateConflictException.class);

        verifyNoInteractions(linkAuditRepository, lapTimingService);
    }

    @Test
    void link_toAnEntryNotInTheRace_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(7L)).thenReturn(List.of(raceEntry(12L)));

        assertThatThrownBy(() -> service().link(7L, "1234567", 11L, 3L))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(linkAuditRepository, lapTimingService);
    }

    @Test
    void link_again_toTheSameEntry_creditsAndRecordsNothing() {
        LiveRaceState state = new LiveRaceState();
        state.retroactiveLinkTransponder("1234567", 11L);
        runningRaceWithEntry11(state);

        assertThat(service().link(7L, "1234567", 11L, 3L)).isZero();

        verifyNoInteractions(linkAuditRepository);
        verify(lapTimingService, never()).linkTransponder(anyLong(), any(), anyLong());
    }

    @Test
    void link_ofATransponderLinkedToAnotherEntry_isRefused() {
        LiveRaceState state = new LiveRaceState();
        state.retroactiveLinkTransponder("1234567", 12L);
        runningRaceWithEntry11(state);

        assertThatThrownBy(() -> service().link(7L, "1234567", 11L, 3L))
                .isInstanceOf(StateConflictException.class);

        verifyNoInteractions(linkAuditRepository);
        verify(lapTimingService, never()).linkTransponder(anyLong(), any(), anyLong());
    }

    @Test
    void link_toAnEntryAlreadyBeingTimed_isRefused() {
        LiveRaceState state = new LiveRaceState();
        state.applyLapPassing(new LapPassingEvent(7L, "1111111", 1_000_000L), 11L, 1_000L);
        runningRaceWithEntry11(state);

        assertThatThrownBy(() -> service().link(7L, "1234567", 11L, 3L))
                .isInstanceOf(StateConflictException.class)
                .hasMessageContaining("already being timed");

        verifyNoInteractions(linkAuditRepository, swapService);
        verify(lapTimingService, never()).linkTransponder(anyLong(), any(), anyLong());
    }

    @Test
    void link_ofASecondNumberAfterAnEarlierLinkCredited_isRefused() {
        LiveRaceState state = new LiveRaceState();
        state.applyLapPassing(new LapPassingEvent(7L, "2222222", 1_000_000L), null, 1_000L);
        state.retroactiveLinkTransponder("2222222", 11L);
        runningRaceWithEntry11(state);

        assertThatThrownBy(() -> service().link(7L, "1234567", 11L, 3L))
                .isInstanceOf(StateConflictException.class);

        verifyNoInteractions(linkAuditRepository);
    }

    @Test
    void link_toAnEntryWithOnlyAMarshalLap_isAllowed() {
        LiveRaceState state = new LiveRaceState();
        state.applyLapDelta(11L, 1);
        runningRaceWithEntry11(state);

        service().link(7L, "1234567", 11L, 3L);

        verify(lapTimingService).linkTransponder(7L, "1234567", 11L);
    }

    @Test
    void link_savesTheNumberOnTheEntry_replacingAnUnseenPrimary() {
        runningRaceWithEntry11(new LiveRaceState());
        entry11("1111111", null);
        when(lapTimingService.countPassingsForTransponder(7L, "1111111")).thenReturn(0);

        service().link(7L, "1234567", 11L, 3L);

        verify(swapService).saveLinkedNumber(5L, 11L, TransponderSlot.PRIMARY, "1234567", 3L);
    }

    @Test
    void link_savesTheNumberAsSecondary_whenThePrimaryIsBeingSeen() {
        runningRaceWithEntry11(new LiveRaceState());
        entry11("1111111", null);
        when(lapTimingService.countPassingsForTransponder(7L, "1111111")).thenReturn(3);

        service().link(7L, "1234567", 11L, 3L);

        verify(swapService).saveLinkedNumber(5L, 11L, TransponderSlot.SECONDARY, "1234567", 3L);
    }

    @Test
    void link_withTwoNumbers_replacesTheOneThatHasNotPassed() {
        runningRaceWithEntry11(new LiveRaceState());
        entry11("1111111", "2222222");
        when(lapTimingService.countPassingsForTransponder(7L, "1111111")).thenReturn(0);
        when(lapTimingService.countPassingsForTransponder(7L, "2222222")).thenReturn(4);

        service().link(7L, "1234567", 11L, 3L);

        verify(swapService).saveLinkedNumber(5L, 11L, TransponderSlot.PRIMARY, "1234567", 3L);
    }

    @Test
    void link_ofANumberTheEntryAlreadyHas_changesNothingOnTheEntry() {
        runningRaceWithEntry11(new LiveRaceState());
        entry11("1234567", null);

        service().link(7L, "1234567", 11L, 3L);

        verifyNoInteractions(swapService);
    }

    @Test
    void link_whenTheEntryCannotTakeTheNumber_stillLinksForTheRace() {
        runningRaceWithEntry11(new LiveRaceState());
        entry11("1111111", null);
        when(swapService.saveLinkedNumber(anyLong(), anyLong(), any(), any(), anyLong()))
                .thenReturn(new SwapResult.TransponderAlreadyAssigned());

        service().link(7L, "1234567", 11L, 3L);

        verify(lapTimingService).linkTransponder(7L, "1234567", 11L);
    }

    @Test
    void link_whenBothNumbersAreInUse_savesItInTheThirdSlot() {
        runningRaceWithEntry11(new LiveRaceState());
        entry11("1111111", "2222222");
        when(lapTimingService.countPassingsForTransponder(7L, "1111111")).thenReturn(2);
        when(lapTimingService.countPassingsForTransponder(7L, "2222222")).thenReturn(4);

        service().link(7L, "1234567", 11L, 3L);

        verify(swapService).saveLinkedNumber(5L, 11L, TransponderSlot.THIRD, "1234567", 3L);
        verify(lapTimingService).linkTransponder(7L, "1234567", 11L);
    }

    @Test
    void link_whenAllFourNumbersAreInUse_addsAnotherNumberAfterThem() {
        runningRaceWithEntry11(new LiveRaceState());
        Entry entry = entry11("1111111", "2222222");
        entry.setThirdTransponderNumber("3333333");
        entry.setFourthTransponderNumber("4444444");
        when(lapTimingService.countPassingsForTransponder(7L, "1111111")).thenReturn(2);
        when(lapTimingService.countPassingsForTransponder(7L, "2222222")).thenReturn(4);

        service().link(7L, "1234567", 11L, 3L);

        verify(swapService).saveLinkedNumber(5L, 11L, TransponderSlot.ADDITIONAL, "1234567", 3L);
        verify(lapTimingService).linkTransponder(7L, "1234567", 11L);
    }

    @Test
    void approveWrongHeat_putsTheDriverOnTheRaceAndLinksTheNumber() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(lapTimingService.stateFor(7L)).thenReturn(new LiveRaceState());
        when(lapTimingService.wrongHeatOf(7L, "2002")).thenReturn(Optional.of(flag(WrongHeatDto.Status.OPEN)));
        when(entryRepository.findById(12L)).thenReturn(Optional.of(entryWith(12L, "2002")));
        // First read, before the driver is added; then link() reads the race again and finds them
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(7L))
                .thenReturn(List.of(raceEntry(11L)), List.of(raceEntry(11L), raceEntry(12L)));

        service().approveWrongHeat(7L, "2002", 3L);

        ArgumentCaptor<RaceEntry> saved = ArgumentCaptor.forClass(RaceEntry.class);
        verify(raceEntryRepository).save(saved.capture());
        assertThat(saved.getValue().getEntryId()).isEqualTo(12L);
        assertThat(saved.getValue().getCarNumber()).isEqualTo(4);
        verify(audit).entry(Actor.official(3L), "WRONG_HEAT_APPROVED");
    }

    @Test
    void disapproveWrongHeat_ofAnApprovedDriver_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(lapTimingService.wrongHeatOf(7L, "2002")).thenReturn(Optional.of(flag(WrongHeatDto.Status.APPROVED)));

        assertThatThrownBy(() -> service().disapproveWrongHeat(7L, "2002", 3L))
                .isInstanceOf(StateConflictException.class);
    }

    @Test
    void disapproveWrongHeat_recordsItAndTellsTheScreensOnceItCommits() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(lapTimingService.wrongHeatOf(7L, "2002")).thenReturn(Optional.of(flag(WrongHeatDto.Status.OPEN)));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service().disapproveWrongHeat(7L, "2002", 3L);
            verify(lapTimingService, never()).decideWrongHeat(anyLong(), any(), any());

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(lapTimingService).decideWrongHeat(7L, "2002", WrongHeatDto.Status.DISAPPROVED);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        verify(audit).entry(Actor.official(3L), "WRONG_HEAT_DISAPPROVED");
    }

    @Test
    void approveWrongHeat_withNoFlag_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(lapTimingService.wrongHeatOf(7L, "2002")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().approveWrongHeat(7L, "2002", 3L))
                .isInstanceOf(StateConflictException.class);
    }

    private static WrongHeatDto flag(WrongHeatDto.Status status) {
        return new WrongHeatDto("2002", 12L, "Sam Ito", 4, "Heat 2", 3, status);
    }

    private static Entry entryWith(long id, String transponder) {
        Entry entry = new Entry();
        entry.setId(id);
        entry.setTransponderNumberSnapshot(transponder);
        return entry;
    }

    private Entry entry11(String primary, String secondary) {
        when(labels.eventOf(7L)).thenReturn(5L);
        // link() counts the unknown number's own passings too
        lenient().when(lapTimingService.countPassingsForTransponder(7L, "1234567")).thenReturn(0);
        Entry entry = new Entry();
        entry.setId(11L);
        entry.setTransponderNumberSnapshot(primary);
        entry.setSecondaryTransponderNumber(secondary);
        when(entryRepository.findById(11L)).thenReturn(Optional.of(entry));
        lenient().when(swapService.saveLinkedNumber(anyLong(), anyLong(), any(), any(), anyLong()))
                .thenReturn(new SwapResult.Success(entry, TransponderSlot.PRIMARY, primary, "1234567"));
        return entry;
    }

    @Test
    void relink_movesTheLinkAuditsItAndChangesTheLiveTimingOnlyAfterCommit() {
        LiveRaceState state = new LiveRaceState();
        state.applyLapPassing(new LapPassingEvent(1L, "9001", 1_000_000L), null);
        state.applyLapPassing(new LapPassingEvent(1L, "9001", 2_000_000L), null);
        state.retroactiveLinkTransponder("9001", 12L);
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(7L)).thenReturn(List.of(raceEntry(11L), raceEntry(12L)));
        when(lapTimingService.stateFor(7L)).thenReturn(state);
        when(lapTimingService.countPassingsForTransponder(7L, "9001")).thenReturn(2);
        TransactionSynchronizationManager.initSynchronization();
        try {
            int moved = service().relink(7L, "9001", 11L, 3L);

            assertThat(moved).isEqualTo(1);
            verify(audit).entry(Actor.official(3L), "TRANSPONDER_LINK_CHANGED");
            verify(lapTimingService, never()).relinkTransponder(anyLong(), any(), any());
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(lapTimingService).relinkTransponder(7L, "9001", 11L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void relink_ofANumberThatIsNotLinked_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(lapTimingService.stateFor(7L)).thenReturn(new LiveRaceState());

        assertThatThrownBy(() -> service().relink(7L, "9001", null, 3L)).isInstanceOf(StateConflictException.class);
    }

    @Test
    void relink_whenTheRaceIsNotRunningOrStopped_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.FINISHED));

        assertThatThrownBy(() -> service().relink(7L, "9001", 11L, 3L)).isInstanceOf(StateConflictException.class);
    }

    @Test
    void swapDrivers_whenARaceIsNotRunningOrStopped_isRefused() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.PENDING));

        assertThatThrownBy(() -> service().swapDrivers(7L, 11L, 12L, 3L)).isInstanceOf(StateConflictException.class);
    }

    @Test
    void swapDrivers_ofDriversWhoHaveNotCrossed_isRefusedAndAuditsNothing() {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(7L)).thenReturn(List.of(raceEntry(11L), raceEntry(12L)));
        when(lapTimingService.stateFor(7L)).thenReturn(new LiveRaceState());

        assertThatThrownBy(() -> service().swapDrivers(7L, 11L, 12L, 3L)).isInstanceOf(StateConflictException.class);
        verifyNoInteractions(audit);
    }

    private void runningRaceWithEntry11(LiveRaceState state) {
        when(raceRepository.getOrThrow(7L)).thenReturn(race(RaceStatus.RUNNING));
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(7L)).thenReturn(List.of(raceEntry(11L)));
        when(lapTimingService.stateFor(7L)).thenReturn(state);
    }

    private static Race race(RaceStatus status) {
        Race race = new Race();
        race.setId(7L);
        race.setStatus(status);
        return race;
    }

    private static RaceEntry raceEntry(long entryId) {
        RaceEntry raceEntry = new RaceEntry();
        raceEntry.setRaceId(7L);
        raceEntry.setEntryId(entryId);
        return raceEntry;
    }

    @Test
    void ownHeatNamesTheHeatOrSaysTheDriverHasNone() {
        WrongHeatDto withHeat = new WrongHeatDto("2002", 12L, "Sam Ito", 4, "Heat 2", 3, WrongHeatDto.Status.OPEN);
        WrongHeatDto noHeat = new WrongHeatDto("2002", 12L, "Sam Ito", 4, null, 3, WrongHeatDto.Status.OPEN);

        assertThat(TransponderLinkService.ownHeat(withHeat)).isEqualTo(", whose own heat is Heat 2");
        assertThat(TransponderLinkService.ownHeat(noHeat)).isEqualTo(", who has no heat in this round");
    }
}
