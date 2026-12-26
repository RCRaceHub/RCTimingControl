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
}
