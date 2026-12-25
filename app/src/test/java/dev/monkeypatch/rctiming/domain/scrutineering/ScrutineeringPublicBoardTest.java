package dev.monkeypatch.rctiming.domain.scrutineering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.query.boards.BoardQuery;
import dev.monkeypatch.rctiming.query.racecontrol.RaceEntriesQuery;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The public board shows a tick or a dash, nothing about a failure (#1163). */
class ScrutineeringPublicBoardTest {

    @Test
    void aFailedDriverIsNotTickedAndTheBoardCarriesNoFailure() {
        ScrutineeringBoardService service = spy(new ScrutineeringBoardService(mock(EventRepository.class), null, null,
                mock(RaceEntriesQuery.class), null, null, mock(ExperimentalSettingsService.class),
                mock(BoardQuery.class), mock(PublicNames.class)));
        ScrutineeringCheckService.ItemStatus required = new ScrutineeringCheckService.ItemStatus(null,
                ScrutineeringCheckService.ItemState.FAILED, "1570 g", true);
        ScrutineeringBoardService.BoardDriver passed = new ScrutineeringBoardService.BoardDriver(1L, "Ann", "14", 1,
                List.of("123"), true, false, List.of(required));
        ScrutineeringBoardService.BoardDriver failed = new ScrutineeringBoardService.BoardDriver(2L, "Bob", "9", 2,
                List.of("456"), false, true, List.of(required));
        doReturn(List.of(new ScrutineeringBoardService.BoardRace(7L, 2L, "4WD Heat 2", "PENDING", false,
                List.of(passed, failed)))).when(service).openRaces(5L);
        // Collaborators are mocks, so wire the few the public view uses
        BoardQuery boardQuery = mock(BoardQuery.class);
        when(boardQuery.resolveEvent(5L)).thenReturn(java.util.Optional.of(new BoardQuery.BoardEvent(5L, "Club day")));
        when(boardQuery.competitorIds(any())).thenReturn(Map.of());
        PublicNames names = mock(PublicNames.class);
        when(names.snapshot()).thenReturn(new PublicNames.Snapshot(Map.of()));
        EventRepository events = mock(EventRepository.class);
        dev.monkeypatch.rctiming.domain.event.Event event = new dev.monkeypatch.rctiming.domain.event.Event();
        event.setScrutineeringMode(dev.monkeypatch.rctiming.domain.event.ScrutineeringMode.HOLD);
        when(events.getOrThrow(5L)).thenReturn(event);
        ExperimentalSettingsService experiments = mock(ExperimentalSettingsService.class);
        when(experiments.isOn("scrutineering")).thenReturn(true);
        ScrutineeringBoardService real = spy(new ScrutineeringBoardService(events, null, null, null, null, null,
                experiments, boardQuery, names));
        doReturn(service.openRaces(5L)).when(real).openRaces(5L);

        ScrutineeringBoardService.PublicBoard board = real.publicBoard(5L);

        assertThat(board.collecting()).isTrue();
        assertThat(board.races().get(0).drivers()).extracting(ScrutineeringBoardService.PublicDriver::checked)
                .containsExactly(true, false);
        assertThat(board.toString()).doesNotContain("1570").doesNotContain("456");
    }
}
