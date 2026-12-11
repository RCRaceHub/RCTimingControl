package dev.monkeypatch.rctiming.timing.voice;

import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import dev.monkeypatch.rctiming.timing.TimingRowsSentEvent;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DriverVoiceServiceTest {

    private ExperimentalSettingsService experiments;
    private LiveTimingHub hub;
    private DriverVoiceService service;

    @BeforeEach
    void setUp() {
        experiments = mock(ExperimentalSettingsService.class);
        hub = mock(LiveTimingHub.class);
        RaceRepository races = mock(RaceRepository.class);
        RoundRepository rounds = mock(RoundRepository.class);
        Race race = mock(Race.class);
        Round round = mock(Round.class);
        when(races.getOrThrow(7L)).thenReturn(race);
        when(race.getRoundId()).thenReturn(70L);
        when(rounds.getOrThrow(70L)).thenReturn(round);
        when(round.getEventId()).thenReturn(4L);
        service = new DriverVoiceService(experiments, hub, races, rounds,
                Clock.fixed(Instant.parse("2026-12-11T12:00:00Z"), ZoneOffset.UTC));
    }

    private static TimingRowsSentEvent table(int laps) {
        LiveTimingRowDto row = new LiveTimingRowDto(1, "Sam", "1", 1, laps, 0L, 12_300L, 12_300L, 12_300L, 11_000L,
                0, 0, null, null, null, false, 0, null, false);
        return new TimingRowsSentEvent(7L, List.of(row));
    }

    @Test
    void sendsACueOnTheEventTopicWhenTheExperimentIsOn() {
        when(experiments.isOn("driverVoice")).thenReturn(true);
        service.onRowsSent(table(1));

        service.onRowsSent(table(2));

        verify(hub).broadcastDriverCue(eq(4L), any(DriverCue.class));
    }

    @Test
    void sendsNothingWhenTheExperimentIsOff() {
        when(experiments.isOn("driverVoice")).thenReturn(false);
        service.onRowsSent(table(1));

        service.onRowsSent(table(2));

        verify(hub, never()).broadcastDriverCue(any(Long.class), any());
    }

    @Test
    void sendsNothingForARaceTheDirectorTurnedOff() {
        when(experiments.isOn("driverVoice")).thenReturn(true);
        service.onRowsSent(table(1));
        service.setRaceEnabled(7L, false);

        service.onRowsSent(table(2));

        verify(hub, never()).broadcastDriverCue(any(Long.class), any());
        assertThat(service.isEnabled(7L)).isFalse();
    }
}
