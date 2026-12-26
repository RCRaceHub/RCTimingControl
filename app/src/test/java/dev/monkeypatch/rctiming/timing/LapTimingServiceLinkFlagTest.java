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
 * A number linked to a driver during a timed heat (#1177 follow-up): the driver takes the flag at their first
 * crossing after time is up, as every other car does, and no crossing after that counts.
 */
class LapTimingServiceLinkFlagTest {

    private static final long RACE = 1L;
    private static final long DURATION_MS = 120_000L;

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
        when(clock.planOf(RACE)).thenReturn(Optional.of(new RaceClockService.RacePlan(DURATION_MS, 0)));
        when(clock.clockOf(anyLong(), any(RaceStatus.class), any())).thenAnswer(inv -> new RaceClockDto(RACE,
                "RUNNING", elapsedMs, DURATION_MS, Math.max(0, DURATION_MS - elapsedMs), true));
    }

    /** A crossing {@code seconds} into the heat, on the race clock and the decoder's. */
    private void cross(String number, long seconds) {
        elapsedMs = seconds * 1_000;
        service.onLapPassing(new LapPassingEvent(RACE, number, seconds * 1_000_000L));
    }

    private int laps(long entryId) {
        return service.peek(RACE).orElseThrow().getPositionSnapshot(entryId).getLapsCompleted();
    }

    private boolean flagged(long entryId) {
        return service.peek(RACE).orElseThrow().flagged.contains(entryId);
    }

    @Test
    void aNumberLinkedMidHeatFlagsTheDriverAtTheirFirstCrossingAfterTimeIsUp() {
        cross("1010", 10);
        cross("9999", 12);
        cross("9999", 40);
        cross("9999", 70);
        elapsedMs = 80_000;
        service.linkTransponder(RACE, "9999", 11L);
        assertThat(laps(11L)).isEqualTo(2);

        cross("9999", 100);
        cross("9999", 118);
        assertThat(flagged(11L)).isFalse();
        cross("9999", 125); // the first crossing after time: the last lap
        assertThat(laps(11L)).isEqualTo(5);
        assertThat(flagged(11L)).isTrue();

        cross("9999", 150);
        cross("9999", 180);
        assertThat(laps(11L)).isEqualTo(5);
    }

    @Test
    void aDriverWhoseOwnNumberWasSeenFirstIsFlaggedAtTheFirstCrossingOnEitherNumber() {
        cross("1011", 10);
        cross("1011", 40);
        cross("9999", 55);
        elapsedMs = 60_000;
        service.linkTransponder(RACE, "9999", 11L);

        cross("1011", 100);
        cross("9999", 130); // time is up: this counts and is the last
        assertThat(flagged(11L)).isTrue();
        int lapsAtFlag = laps(11L);

        cross("1011", 140);
        cross("9999", 160);
        assertThat(laps(11L)).isEqualTo(lapsAtFlag);
    }

    @Test
    void aLinkMadeAfterTimeIsUpDoesNotCreditCrossingsPastTheDriversLastLap() {
        cross("9999", 12);
        cross("9999", 40);
        cross("9999", 70);
        cross("9999", 100);
        cross("9999", 125);
        cross("9999", 150);
        cross("9999", 180);
        elapsedMs = 190_000;
        service.linkTransponder(RACE, "9999", 11L);

        // Without a race start recorded the replay cannot tell where time ran out; the live path does the rest
        cross("9999", 200);
        assertThat(flagged(11L)).isTrue();
        int lapsAtFlag = laps(11L);
        cross("9999", 230);
        assertThat(laps(11L)).isEqualTo(lapsAtFlag);
    }
}
