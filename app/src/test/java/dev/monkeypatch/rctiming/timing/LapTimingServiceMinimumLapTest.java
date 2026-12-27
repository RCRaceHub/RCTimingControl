package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.club.LiveTimingSettings;
import dev.monkeypatch.rctiming.domain.club.LiveTimingSettingsChangedEvent;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.query.racecontrol.LapThresholdQuery;
import dev.monkeypatch.rctiming.timing.dto.IgnoredLapDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** An ignored crossing is flashed and published for the audit, and a changed minimum reaches a running race (#1193). */
class LapTimingServiceMinimumLapTest {

    private final LiveTimingHub hub = mock(LiveTimingHub.class);
    private final RaceEntryRepository raceEntryRepository = mock(RaceEntryRepository.class);
    private final EntryRepository entryRepository = mock(EntryRepository.class);
    private final LapThresholdQuery thresholds = mock(LapThresholdQuery.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private LapTimingService service;

    @BeforeEach
    void setUp() {
        service = new LapTimingService(hub, raceEntryRepository, entryRepository, mock(CompetitorRepository.class),
                thresholds, mock(RaceClockService.class), publisher);
        RaceEntry inRace = new RaceEntry();
        inRace.setRaceId(7L);
        inRace.setEntryId(1L);
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(7L)).thenReturn(List.of(inRace));
        Entry entry = new Entry();
        entry.setId(1L);
        entry.setTransponderNumberSnapshot("1001");
        when(entryRepository.findAllById(any())).thenReturn(List.of(entry));
        when(thresholds.minimumLapsForRace(7L)).thenReturn(Map.of(1L, 7_000L));
    }

    private void pass(long seconds) {
        service.onLapPassing(new LapPassingEvent(7L, "1001", seconds * 1_000_000L));
    }

    @Test
    void anIgnoredCrossingIsBroadcastAndPublished() {
        pass(10);
        pass(12);

        ArgumentCaptor<IgnoredLapDto> sent = ArgumentCaptor.forClass(IgnoredLapDto.class);
        verify(hub).broadcastIgnoredLap(eq(7L), sent.capture());
        assertThat(sent.getValue().sinceMs()).isEqualTo(2_000);
        assertThat(sent.getValue().minimumMs()).isEqualTo(7_000);
        verify(publisher).publishEvent(new LapIgnoredEvent(7L, 1L, 2_000, 7_000));
    }

    @Test
    void aSavedSettingsChangeReachesARunningRace() {
        pass(10);
        when(thresholds.minimumLapsForRace(7L)).thenReturn(Map.of());

        service.onLiveTimingSettingsChanged(new LiveTimingSettingsChangedEvent(LiveTimingSettings.defaults()));
        pass(12);

        assertThat(service.peek(7L).orElseThrow().calculatePositions().get(0).lapsCompleted()).isEqualTo(1);
    }
}
