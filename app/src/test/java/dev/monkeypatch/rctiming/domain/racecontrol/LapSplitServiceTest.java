package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.race.LapSplit;
import dev.monkeypatch.rctiming.domain.race.LapSplitRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshot;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto.PositionAtLap;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundStatus;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import dev.monkeypatch.rctiming.resultsexport.FinishedRaceCorrected;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LapSplitServiceTest {

    private static final long RACE = 7L;
    private static final long ENTRY = 11L;

    @Mock RaceRepository raceRepository;
    @Mock RoundRepository roundRepository;
    @Mock LapSplitRepository lapSplitRepository;
    @Mock ResultSnapshotRepository resultSnapshotRepository;
    @Mock ResultSnapshotJson snapshotJson;
    @Mock UserRepository userRepository;
    @Mock ApplicationEventPublisher eventPublisher;

    private LapSplitService service;
    private Race race;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        service = new LapSplitService(raceRepository, roundRepository, lapSplitRepository,
                resultSnapshotRepository, snapshotJson, userRepository, eventPublisher, clock);
        race = new Race();
        race.setId(RACE);
        race.setRoundId(3L);
        race.setStatus(RaceStatus.FINISHED);
        when(raceRepository.getOrThrow(RACE)).thenReturn(race);
    }

    private void roundsInEvent(RoundStatus laterStatus) {
        Round current = round(3L, 1, RoundStatus.RUNNING);
        Round later = round(4L, 2, laterStatus);
        when(roundRepository.getOrThrow(3L)).thenReturn(current);
        when(roundRepository.findByEventIdOrderBySequenceInEvent(5L)).thenReturn(List.of(current, later));
    }

    private static Round round(long id, int sequence, RoundStatus status) {
        Round round = new Round();
        round.setId(id);
        round.setEventId(5L);
        round.setSequenceInEvent(sequence);
        round.setStatus(status);
        return round;
    }

    private void storedLap(long lapMs) {
        ResultSnapshot snapshot = new ResultSnapshot();
        snapshot.setLapHistoryJson("[]");
        when(resultSnapshotRepository.findByRaceId(RACE)).thenReturn(Optional.of(snapshot));
        when(snapshotJson.lapHistory(RACE, "[]")).thenReturn(List.of(new PositionAtLap(6, ENTRY, 3, lapMs)));
    }

    @Test
    void splitSavesTheCorrectionAndAsksForTheResultToBeRebuilt() {
        roundsInEvent(RoundStatus.PENDING);
        storedLap(41_900L);

        LapSplit saved = service.split(RACE, ENTRY, 6, 20_900L, " Decoder missed it ", false, 9L);

        assertThat(saved.getOriginalLapMs()).isEqualTo(41_900L);
        assertThat(saved.getFirstPartMs()).isEqualTo(20_900L);
        assertThat(saved.getReason()).isEqualTo("Decoder missed it");
        assertThat(saved.getSplitAt()).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"));
        verify(lapSplitRepository).save(saved);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new FinishedRaceCorrected(RACE));
    }

    @Test
    void splitOfAHeatThatHasNotFinishedIsRefused() {
        race.setStatus(RaceStatus.RUNNING);

        assertThatThrownBy(() -> service.split(RACE, ENTRY, 6, 20_900L, null, false, 9L))
                .isInstanceOf(StateConflictException.class);
        verify(lapSplitRepository, never()).save(any());
    }

    @Test
    void splitOfAnEarlierRoundIsRefusedOnceALaterRoundHasStarted() {
        roundsInEvent(RoundStatus.RUNNING);

        assertThatThrownBy(() -> service.split(RACE, ENTRY, 6, 20_900L, null, false, 9L))
                .isInstanceOf(StateConflictException.class)
                .hasMessageContaining("locked");
        verify(lapSplitRepository, never()).save(any());
    }

    @Test
    void anAdminCanUnlockAnEarlierRound() {
        roundsInEvent(RoundStatus.COMPLETED);
        storedLap(41_900L);

        service.split(RACE, ENTRY, 6, 20_900L, null, true, 9L);

        verify(lapSplitRepository).save(any(LapSplit.class));
    }

    @Test
    void aSplitOutsideTheLapIsRefused() {
        roundsInEvent(RoundStatus.PENDING);
        storedLap(41_900L);

        assertThatThrownBy(() -> service.split(RACE, ENTRY, 6, 41_900L, null, false, 9L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.split(RACE, ENTRY, 6, 0L, null, false, 9L))
                .isInstanceOf(IllegalArgumentException.class);
        verify(lapSplitRepository, never()).save(any());
    }

    @Test
    void aLapThatWasSplitAlreadyIsRefused() {
        roundsInEvent(RoundStatus.PENDING);
        storedLap(41_900L);
        when(lapSplitRepository.existsByRaceIdAndEntryIdAndLapNumber(RACE, ENTRY, 6)).thenReturn(true);

        assertThatThrownBy(() -> service.split(RACE, ENTRY, 6, 20_900L, null, false, 9L))
                .isInstanceOf(StateConflictException.class);
    }

    @Test
    void aLapTheCarNeverDroveIsNotFound() {
        roundsInEvent(RoundStatus.PENDING);
        storedLap(41_900L);

        assertThatThrownBy(() -> service.split(RACE, ENTRY, 99, 20_900L, null, false, 9L))
                .isInstanceOf(EntityNotFoundException.class);
    }
}
