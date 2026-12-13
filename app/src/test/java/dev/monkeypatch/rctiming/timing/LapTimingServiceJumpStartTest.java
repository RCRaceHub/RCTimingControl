package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.format.JumpStartRule;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.query.racecontrol.LapThresholdQuery;
import dev.monkeypatch.rctiming.timing.dto.JumpStartDto;
import dev.monkeypatch.rctiming.timing.dto.RaceClockDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A car that crosses the line before its turn in a stagger start is reported to the referee. */
class LapTimingServiceJumpStartTest {

    private static final long RACE = 1L;
    private static final long INTERVAL_MS = 10_000;

    private LiveTimingHub hub;
    private ApplicationEventPublisher publisher;
    private LapTimingService service;
    private RaceClockService clock;
    private long elapsedMs;

    @BeforeEach
    void setUp() {
        hub = mock(LiveTimingHub.class);
        RaceEntryRepository raceEntries = mock(RaceEntryRepository.class);
        EntryRepository entries = mock(EntryRepository.class);
        clock = mock(RaceClockService.class);
        publisher = mock(ApplicationEventPublisher.class);
        service = new LapTimingService(hub, raceEntries, entries, mock(CompetitorRepository.class),
                mock(LapThresholdQuery.class), clock, publisher);

        // Entry 10 is called first (offset 0), entry 20 second (offset 10 s)
        when(raceEntries.findByRaceIdOrderByGridPosition(RACE)).thenReturn(List.of(raceEntry(10L, 1), raceEntry(20L, 2)));
        when(entries.findById(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            Entry entry = new Entry();
            entry.setId(id);
            entry.setTransponderNumberSnapshot(String.valueOf(id * 100));
            entry.setStatus(EntryStatus.CONFIRMED);
            return Optional.of(entry);
        });
        Entry first = new Entry();
        first.setId(10L);
        first.setTransponderNumberSnapshot("1000");
        first.setStatus(EntryStatus.CONFIRMED);
        Entry second = new Entry();
        second.setId(20L);
        second.setTransponderNumberSnapshot("2000");
        second.setStatus(EntryStatus.CONFIRMED);
        when(entries.findAllById(any())).thenReturn(List.of(first, second));

        when(clock.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, INTERVAL_MS)));
        when(clock.clockOf(anyLong(), any(RaceStatus.class), any())).thenAnswer(inv -> new RaceClockDto(RACE,
                "RUNNING", elapsedMs, 300_000L, 300_000L - elapsedMs, true));
    }

    private static RaceEntry raceEntry(long entryId, int gridPosition) {
        RaceEntry raceEntry = new RaceEntry();
        raceEntry.setRaceId(RACE);
        raceEntry.setEntryId(entryId);
        raceEntry.setGridPosition(gridPosition);
        return raceEntry;
    }

    private void pass(String transponder, long seconds) {
        service.onLapPassing(new LapPassingEvent(RACE, transponder, seconds * 1_000_000L));
    }

    @Test
    void aJumpStartCrossingIsNotCountedAndTheNextOneStartsTheFirstLap() {
        elapsedMs = 4_000;
        pass("2000", 100);
        elapsedMs = 20_000;
        pass("2000", 116);
        elapsedMs = 80_000;
        pass("2000", 176);

        assertThat(service.jumpStartsOf(RACE)).hasSize(1);
        // The first counted crossing is the one after the slot, so the lap it ends is 60 s, not 76 s
        assertThat(service.peek(RACE).orElseThrow().lapsCompleted(20L)).isEqualTo(1);
    }

    @Test
    void aSecondEarlyCrossingIsAlsoIgnoredAndTheCarIsFlaggedOnce() {
        elapsedMs = 1_000;
        pass("2000", 100);
        elapsedMs = 3_000;
        pass("2000", 102);

        assertThat(service.jumpStartsOf(RACE)).hasSize(1);
        assertThat(service.peek(RACE).orElseThrow().lapsCompleted(20L)).isZero();
    }

    @Test
    void aCrossingAtTheEdgeOfTheGraceIsCounted() {
        elapsedMs = 9_750;
        pass("2000", 100);

        assertThat(service.jumpStartsOf(RACE)).isEmpty();
        assertThat(service.peek(RACE).orElseThrow().hasCrossedStart(20L)).isTrue();
    }

    @Test
    void aCarCrossingBeforeItsTurnIsReportedOnce() {
        elapsedMs = 4_000;
        pass("2000", 100);
        elapsedMs = 5_000;
        pass("2000", 101);

        List<JumpStartDto> jumpStarts = service.jumpStartsOf(RACE);
        assertThat(jumpStarts).hasSize(1);
        assertThat(jumpStarts.get(0).entryId()).isEqualTo(20L);
        assertThat(jumpStarts.get(0).earlyMs()).isEqualTo(6_000);
        verify(hub, times(1)).broadcastJumpStarts(RACE, jumpStarts);
        verify(publisher, times(1)).publishEvent(new JumpStartDetectedEvent(RACE, 20L, 6_000));
    }

    @Test
    void takingNoActionKeepsTheCarListedButMarksItDismissed() {
        elapsedMs = 4_000;
        pass("2000", 100);

        assertThat(service.openJumpStart(RACE, 20L)).isPresent();
        service.dismissJumpStart(RACE, 20L);

        List<JumpStartDto> jumpStarts = service.jumpStartsOf(RACE);
        assertThat(jumpStarts).hasSize(1);
        assertThat(jumpStarts.get(0).dismissed()).isTrue();
        assertThat(service.openJumpStart(RACE, 20L)).isEmpty();
        verify(hub, times(2)).broadcastJumpStarts(eq(RACE), any());
    }

    @Test
    void dismissingTwiceBroadcastsOnce() {
        elapsedMs = 4_000;
        pass("2000", 100);

        service.dismissJumpStart(RACE, 20L);
        service.dismissJumpStart(RACE, 20L);

        verify(hub, times(2)).broadcastJumpStarts(eq(RACE), any());
    }

    @Test
    void aCarThatDidNotJumpHasNothingToDismiss() {
        elapsedMs = 12_000;
        pass("2000", 100);

        assertThat(service.openJumpStart(RACE, 20L)).isEmpty();
        assertThat(service.openJumpStart(RACE, 99L)).isEmpty();
        service.dismissJumpStart(RACE, 20L);
        verify(hub, never()).broadcastJumpStarts(anyLong(), any());
    }

    @Test
    void releasingTheRaceClearsTheAlertsOnOpenScreens() {
        elapsedMs = 4_000;
        pass("2000", 100);

        service.releaseState(RACE);

        assertThat(service.jumpStartsOf(RACE)).isEmpty();
        verify(hub).broadcastJumpStarts(RACE, List.of());
    }

    @Test
    void aCarCrossingAfterItsTurnIsNotReported() {
        elapsedMs = 12_000;
        pass("2000", 100);
        elapsedMs = 100;
        pass("1000", 101);

        assertThat(service.jumpStartsOf(RACE)).isEmpty();
        verify(hub, never()).broadcastJumpStarts(anyLong(), any());
        verify(publisher, never()).publishEvent(any(JumpStartDetectedEvent.class));
    }

    @Test
    void aCarWithinTheGraceOfItsTurnIsNotReported() {
        elapsedMs = INTERVAL_MS - LapTimingService.JUMP_START_GRACE_MS;
        pass("2000", 100);

        assertThat(service.jumpStartsOf(RACE)).isEmpty();
    }

    @Test
    void aRaceThatIsNotStaggeredNeverReportsAJumpStart() {
        clock = mock(RaceClockService.class);
        when(clock.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, 0)));
        when(clock.clockOf(anyLong(), any(RaceStatus.class), any())).thenAnswer(inv -> new RaceClockDto(RACE,
                "RUNNING", 0, 300_000L, 300_000L, true));
        RaceEntryRepository raceEntries = mock(RaceEntryRepository.class);
        EntryRepository entries = mock(EntryRepository.class);
        Entry entry = new Entry();
        entry.setId(20L);
        entry.setTransponderNumberSnapshot("2000");
        entry.setStatus(EntryStatus.CONFIRMED);
        when(raceEntries.findByRaceIdOrderByGridPosition(RACE)).thenReturn(List.of(raceEntry(20L, 2)));
        when(entries.findAllById(any())).thenReturn(List.of(entry));
        when(entries.findById(anyLong())).thenReturn(Optional.of(entry));
        LapTimingService together = new LapTimingService(hub, raceEntries, entries, mock(CompetitorRepository.class),
                mock(LapThresholdQuery.class), clock, mock(ApplicationEventPublisher.class));

        together.onLapPassing(new LapPassingEvent(RACE, "2000", 100_000_000L));

        assertThat(together.jumpStartsOf(RACE)).isEmpty();
        verify(hub, never()).broadcastJumpStarts(anyLong(), any());
    }

    /** Uses the rule and loop time for the race; call before the first passing, which makes the race's state. */
    private void usePlan(JumpStartRule rule, long startLineToLoopMs) {
        when(clock.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(300_000L, INTERVAL_MS, null,
                null, rule, startLineToLoopMs)));
    }

    @Test
    void underCountAndPenaliseTheEarlyCrossingCountsAsTheStartButIsStillFlagged() {
        usePlan(JumpStartRule.COUNT_AND_PENALISE, 0);
        elapsedMs = 4_000;
        pass("2000", 100);
        elapsedMs = 64_000;
        pass("2000", 160);

        assertThat(service.jumpStartsOf(RACE)).hasSize(1);
        LiveRaceState state = service.peek(RACE).orElseThrow();
        // The early crossing started the car's first lap, so the second crossing completes it
        assertThat(state.lapsCompleted(20L)).isEqualTo(1);
        assertThat(state.startOffsetMs(20L)).isEqualTo(INTERVAL_MS);
    }

    @Test
    void underKeepSlotWindowTheWindowStaysAtTheSlotEvenThoughTheFirstCountedCrossingIsLater() {
        usePlan(JumpStartRule.KEEP_SLOT_WINDOW, 0);
        elapsedMs = 4_000;
        pass("2000", 100);
        elapsedMs = 20_000;
        pass("2000", 116);

        LiveRaceState state = service.peek(RACE).orElseThrow();
        assertThat(service.jumpStartsOf(RACE)).hasSize(1);
        assertThat(state.lapsCompleted(20L)).isZero();
        assertThat(state.startOffsetMs(20L)).isEqualTo(INTERVAL_MS);
    }

    @Test
    void underTheDefaultRuleTheWindowMovesToTheNextCrossing() {
        elapsedMs = 4_000;
        pass("2000", 100);
        elapsedMs = 20_000;
        pass("2000", 116);

        assertThat(service.peek(RACE).orElseThrow().startOffsetMs(20L)).isEqualTo(20_000);
    }

    @Test
    void aCrossingBeforeTheSlotPlusTheLoopTimeIsAJumpStartButOneAfterItIsNot() {
        usePlan(JumpStartRule.LOSE_EARLY_LAP, 2_000);
        // The slot is 10 s and the loop is 2 s on: 11 s is early (less 250 ms grace is 11.75 s), 11.9 s is on time
        elapsedMs = 11_000;
        pass("2000", 100);
        assertThat(service.jumpStartsOf(RACE)).hasSize(1);
        assertThat(service.jumpStartsOf(RACE).get(0).earlyMs()).isEqualTo(1_000);
    }

    @Test
    void aCrossingAfterTheSlotPlusTheLoopTimeIsNotAJumpStart() {
        usePlan(JumpStartRule.LOSE_EARLY_LAP, 2_000);
        elapsedMs = 11_900;
        pass("2000", 100);

        assertThat(service.jumpStartsOf(RACE)).isEmpty();
        assertThat(service.peek(RACE).orElseThrow().hasCrossedStart(20L)).isTrue();
    }
}
