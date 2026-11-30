package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.result.ResultSnapshotService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The triple A sit-out rule: the winner of A legs 1 and 2 comes off leg 3's grid (#945). */
class FinalLegSitOutServiceTest {

    private static final long CLASS_ID = 5L;
    private static final long ROUND_ID = 9L;

    private final RaceRepository raceRepository = mock(RaceRepository.class);
    private final RaceEntryRepository raceEntryRepository = mock(RaceEntryRepository.class);
    private final EventClassRepository eventClassRepository = mock(EventClassRepository.class);
    private final RaceFormatService raceFormatService = mock(RaceFormatService.class);
    private final ResultSnapshotService resultSnapshotService = mock(ResultSnapshotService.class);
    private FinalLegSitOutService service;
    private Race leg1;
    private Race leg2;
    private Race leg3;

    @BeforeEach
    void setUp() {
        service = new FinalLegSitOutService(raceRepository, raceEntryRepository, mock(RoundRepository.class),
                eventClassRepository, raceFormatService, resultSnapshotService,
                mock(AuditService.class, RETURNS_DEEP_STUBS));
        leg1 = leg(101L, 1, RaceStatus.FINISHED);
        leg2 = leg(102L, 2, RaceStatus.FINISHED);
        leg3 = leg(103L, 3, RaceStatus.PENDING);
        when(raceRepository.findByRoundIdOrderBySequenceInRound(ROUND_ID)).thenReturn(List.of(leg1, leg2, leg3));
        EventClass eventClass = new EventClass();
        when(eventClassRepository.findById(CLASS_ID)).thenReturn(Optional.of(eventClass));
        when(raceFormatService.doubleWinnerSitsOut(eventClass)).thenReturn(true);
        when(resultSnapshotService.finishingOrder(101L)).thenReturn(List.of(7L, 8L, 9L));
        when(resultSnapshotService.finishingOrder(102L)).thenReturn(List.of(7L, 9L, 8L));
        when(raceEntryRepository.findByRaceIdOrderByGridPosition(103L))
                .thenReturn(List.of(onGrid(7L, 1), onGrid(8L, 2), onGrid(9L, 3)));
    }

    private static Race leg(long id, int heat, RaceStatus status) {
        Race race = new Race();
        race.setId(id);
        race.setRoundId(ROUND_ID);
        race.setEventClassId(CLASS_ID);
        race.setFinalLetter("A");
        race.setHeatNumber(heat);
        race.setSequenceInRound(heat);
        race.setStatus(status);
        return race;
    }

    private static RaceEntry onGrid(long entryId, int position) {
        RaceEntry entry = new RaceEntry();
        entry.setEntryId(entryId);
        entry.setGridPosition(position);
        return entry;
    }

    @Test
    void takesTheWinnerOfTheFirstTwoLegsOffTheThirdLegsGrid() {
        assertThat(service.applyAfterLeg(leg2)).contains(7L);

        verify(raceEntryRepository).deleteAll(any(Iterable.class));
    }

    @Test
    void leavesTheGridAloneWhenTheLegsHadDifferentWinners() {
        when(resultSnapshotService.finishingOrder(102L)).thenReturn(List.of(8L, 7L, 9L));

        assertThat(service.applyAfterLeg(leg2)).isEmpty();

        verify(raceEntryRepository, never()).deleteAll(any(Iterable.class));
    }

    @Test
    void doesNothingAfterLegOneOrWhenTheFormatDoesNotAskForIt() {
        assertThat(service.applyAfterLeg(leg1)).isEmpty();

        when(raceFormatService.doubleWinnerSitsOut(any())).thenReturn(false);
        assertThat(service.applyAfterLeg(leg2)).isEmpty();
        verify(raceEntryRepository, never()).deleteAll(any(Iterable.class));
    }

    @Test
    void doesNothingOnceTheThirdLegHasBeenCalled() {
        leg3.setStatus(RaceStatus.GRID);

        assertThat(service.applyAfterLeg(leg2)).isEmpty();

        verify(raceEntryRepository, never()).deleteAll(any(Iterable.class));
    }
}
