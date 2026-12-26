package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.query.racecontrol.LapThresholdQuery;
import dev.monkeypatch.rctiming.timing.dto.RaceClockDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A number linked during a staggered heat: the car's own time starts at its first crossing after its slot, which the
 * replay of the number's earlier crossings must settle, so the car is flagged at its first crossing after its own
 * window ends and not a whole race length after the link.
 */
class LapTimingServiceLinkStaggerTest {

    private static final long RACE = 1L;
    private static final long START_MS = 1_000_000L;
    private static final long DURATION_MS = 60_000L;

    private LapTimingService service;
    private long elapsedMs;

    @BeforeEach
    void setUp() {
        RaceEntryRepository raceEntries = mock(RaceEntryRepository.class);
        EntryRepository entries = mock(EntryRepository.class);
        RaceClockService clock = mock(RaceClockService.class);
        service = new LapTimingService(mock(LiveTimingHub.class), raceEntries, entries,
                mock(CompetitorRepository.class), mock(LapThresholdQuery.class), clock,
                mock(ApplicationEventPublisher.class));
        List<RaceEntry> grid = new ArrayList<>();
        List<Entry> found = new ArrayList<>();
        for (long id : new long[]{10L, 11L}) {
            RaceEntry raceEntry = new RaceEntry();
            raceEntry.setRaceId(RACE);
            raceEntry.setEntryId(id);
            grid.add(raceEntry);
            Entry entry = new Entry();
            entry.setId(id);
            entry.setTransponderNumberSnapshot(String.valueOf(1000 + id));
            entry.setStatus(EntryStatus.CONFIRMED);
            found.add(entry);
        }
        when(raceEntries.findByRaceIdOrderByGridPosition(RACE)).thenReturn(grid);
        when(entries.findAllById(any())).thenReturn(found);
        when(entries.findById(anyLong())).thenAnswer(inv -> found.stream()
                .filter(e -> e.getId().equals(inv.getArgument(0))).findFirst());
        when(clock.startOf(RACE)).thenReturn(Optional.of(new RaceClockService.RaceStart(START_MS, false)));
        when(clock.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(DURATION_MS, 5_000L)));
        when(clock.clockOf(anyLong(), any(RaceStatus.class), any())).thenAnswer(inv -> new RaceClockDto(RACE,
                "RUNNING", elapsedMs, DURATION_MS, Math.max(0, DURATION_MS - elapsedMs), true));
    }

    /** A crossing {@code seconds} into the heat, on the race clock and the decoder's. */
    private void cross(String number, long seconds) {
        elapsedMs = seconds * 1_000;
        service.onLapPassing(new LapPassingEvent(RACE, number, (START_MS + seconds * 1_000) * 1_000L));
    }

    private int laps(long entryId) {
        return service.peek(RACE).orElseThrow().getPositionSnapshot(entryId).getLapsCompleted();
    }

    private boolean flagged(long entryId) {
        return service.peek(RACE).orElseThrow().flagged.contains(entryId);
    }

    @Test
    void aNumberLinkedMidHeatKeepsTheStartItsEarlierCrossingsSettled() {
        cross("9999", 8);
        cross("9999", 18);
        cross("9999", 28);
        cross("9999", 38);
        elapsedMs = 40_000;
        service.linkTransponder(RACE, "9999", 11L);

        cross("9999", 48);
        cross("9999", 58);
        cross("9999", 66);
        assertThat(flagged(11L)).isFalse();
        cross("9999", 74); // the window began at the first crossing, 8 s, so it ended at 68 s
        assertThat(flagged(11L)).isTrue();
        assertThat(laps(11L)).isEqualTo(7);

        cross("9999", 84);
        cross("9999", 94);
        assertThat(laps(11L)).isEqualTo(7);
    }

    @Test
    void aNumberRelinkedMidHeatSettlesTheNewDriversStartFromItsFirstCrossing() {
        cross("9999", 8);
        cross("9999", 18);
        cross("9999", 28);
        cross("9999", 38);
        elapsedMs = 40_000;
        service.linkTransponder(RACE, "9999", 11L);
        cross("9999", 48);
        elapsedMs = 50_000;
        service.relinkTransponder(RACE, "9999", 10L);

        cross("9999", 58);
        cross("9999", 66);
        assertThat(flagged(10L)).isFalse();
        cross("9999", 74); // the window began at the first crossing, 8 s, so it ended at 68 s
        assertThat(flagged(10L)).isTrue();
        assertThat(laps(10L)).isEqualTo(7);
    }

    @Test
    void driversWhoseTransponderWereSwappedStartFromTheOtherNumbersFirstCrossing() {
        cross("1010", 8);
        cross("1011", 12);
        cross("1010", 18);
        cross("1011", 22);
        elapsedMs = 30_000;
        service.swapTransponders(RACE, 10L, 11L);

        // Driver 11 now owns 1010, which first crossed at 8 s: the window ended at 68 s, not 72 s as 1011's 12 s gives
        cross("1010", 38);
        cross("1010", 48);
        cross("1010", 58);
        assertThat(flagged(11L)).isFalse();
        cross("1010", 70);
        assertThat(flagged(11L)).isTrue();
    }

    @Test
    void aReplayAfterARacePauseCountsTheClockWithoutTheStop() {
        LiveRaceState state = service.stateFor(RACE);
        state.pauseStallClocks(START_MS + 20_000);
        state.restartStallClocks(START_MS + 30_000);
        // Wall time and race clock differ by the 10 s stop after 30 s
        crossAt("9999", 8, 8);
        crossAt("9999", 18, 18);
        crossAt("9999", 38, 28);
        crossAt("9999", 48, 38);
        crossAt("9999", 58, 48);
        crossAt("9999", 68, 58);
        crossAt("9999", 78, 68); // the window began at 8 s on the clock: this is the first crossing after 68 s
        elapsedMs = 90_000;
        service.linkTransponder(RACE, "9999", 11L);

        assertThat(laps(11L)).isEqualTo(6);
        assertThat(flagged(11L)).isTrue();
    }

    private void crossAt(String number, long wallSeconds, long clockSeconds) {
        elapsedMs = clockSeconds * 1_000;
        service.onLapPassing(new LapPassingEvent(RACE, number, (START_MS + wallSeconds * 1_000) * 1_000L));
    }

    private void crossMs(String number, long ms) {
        elapsedMs = ms;
        service.onLapPassing(new LapPassingEvent(RACE, number, (START_MS + ms) * 1_000L));
    }

    private List<Long> lapTimes(long entryId) {
        return service.peek(RACE).orElseThrow().getPositionSnapshot(entryId).getLapTimes();
    }

    @Test
    void aCrossingIgnoredAsEarlyForTheFirstOwnerCountsForTheDriverWhoGetsTheNumberInASwap() {
        // Entry 11's slot is 5 s: its number's crossing at 0.782 s was a jump start and was not counted.
        // Entry 10 (slot 0) was carrying that number, so after the swap that crossing starts its race.
        crossMs("1011", 782);
        crossMs("1011", 11_566);
        crossMs("1010", 6_100);
        crossMs("1011", 20_843);
        crossMs("1010", 16_100);
        elapsedMs = 28_000;
        service.swapTransponders(RACE, 10L, 11L);

        crossMs("1011", 30_872);
        crossMs("1011", 40_903);
        crossMs("1011", 52_687);
        assertThat(flagged(10L)).isFalse();
        crossMs("1011", 63_219); // the window began at 0.782 s and ended at 60.782 s
        assertThat(flagged(10L)).isTrue();
        crossMs("1011", 73_503);

        assertThat(laps(10L)).isEqualTo(6);
        assertThat(lapTimes(10L)).containsExactly(10_784L, 9_277L, 10_029L, 10_031L, 11_784L, 10_532L);
    }

    @Test
    void aCrossingIgnoredAsEarlyForTheFirstOwnerCountsForTheDriverARelinkMovesTheNumberTo() {
        elapsedMs = 100;
        service.linkTransponder(RACE, "9999", 11L);
        // entry 11's slot is 5 s, so its first crossing at 0.782 s is a jump start and is not counted
        crossMs("9999", 782);
        crossMs("9999", 11_566);
        crossMs("9999", 20_843);
        elapsedMs = 26_000;
        service.relinkTransponder(RACE, "9999", 10L);

        crossMs("9999", 30_872);
        crossMs("9999", 40_903);
        crossMs("9999", 52_687);
        crossMs("9999", 63_219);

        assertThat(flagged(10L)).isTrue();
        assertThat(lapTimes(10L)).containsExactly(10_784L, 9_277L, 10_029L, 10_031L, 11_784L, 10_532L);
    }

    @Test
    void aSwapForgetsTheOldJumpStartSoALateStartIsNotHeldToTheSlot() {
        service.stateFor(RACE).putStaggerRules(dev.monkeypatch.rctiming.domain.format.JumpStartRule.KEEP_SLOT_WINDOW, 0);
        crossMs("1011", 2_000); // entry 11's slot is 5 s: a jump start, which keeps its slot window
        crossMs("1011", 9_000);
        crossMs("1010", 6_000);
        crossMs("1010", 16_000);
        elapsedMs = 20_000;
        service.swapTransponders(RACE, 10L, 11L);

        // entry 11 now has 1010, whose first crossing is at 6 s: on time for its slot of 5 s, a late start of 6 s
        assertThat(service.stateFor(RACE).startOffsetMs(11L)).isEqualTo(6_000L);
        assertThat(service.stateFor(RACE).jumpStartEarlyMs).doesNotContainKey(11L);
    }

    @Test
    void aSwapNotesAJumpStartTheNewOwnerMakesEvenWhenTheRuleCountsIt() {
        service.stateFor(RACE).putStaggerRules(
                dev.monkeypatch.rctiming.domain.format.JumpStartRule.COUNT_AND_PENALISE, 0);
        crossMs("1010", 2_000);
        crossMs("1010", 12_000);
        crossMs("1011", 9_000);
        crossMs("1011", 19_000);
        elapsedMs = 20_000;
        service.swapTransponders(RACE, 10L, 11L);

        // entry 11 now owns 1010, which crossed at 2 s, 3 s before its slot
        assertThat(service.stateFor(RACE).jumpStartEarlyMs).containsKey(11L);
        assertThat(laps(11L)).isEqualTo(1);
    }

    @Test
    void aSwapListsAJumpStartTheNewOwnerMakesUnderTheDefaultRule() {
        crossMs("1010", 2_237);
        crossMs("1010", 12_000);
        crossMs("1011", 9_000);
        crossMs("1011", 19_000);
        elapsedMs = 20_000;
        service.swapTransponders(RACE, 10L, 11L);

        // entry 11 (slot 5 s) now owns 1010, which first crossed at 2.237 s
        assertThat(service.jumpStartsOf(RACE)).extracting(dev.monkeypatch.rctiming.timing.dto.JumpStartDto::entryId)
                .containsExactly(11L);
    }
}
