package dev.monkeypatch.rctiming.screens;

import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.round.AutoRunService;
import dev.monkeypatch.rctiming.screens.viewer.ViewerStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Showing a finished heat's results on the screens and taking them down again: off by default, never wiping an official's page. */
class ScreenHeatResultsHookTest {

    private static final String URL = "http://10.0.0.5:8080/boards/results?event=9";
    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");

    private final MessageSettingsService settings = mock(MessageSettingsService.class);
    private final ScreenControlService controls = mock(ScreenControlService.class);
    private final BoardPageCatalog pages = mock(BoardPageCatalog.class);
    private final AutoRunService autoRun = mock(AutoRunService.class);
    private final RaceRepository races = mock(RaceRepository.class);
    private final EventClassRepository eventClasses = mock(EventClassRepository.class);
    private final RoundRepository rounds = mock(RoundRepository.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
    private final Clock clock = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private final ScreenHeatResultsHook hook =
            new ScreenHeatResultsHook(settings, controls, pages, autoRun, races, eventClasses, rounds, clock);

    @BeforeEach
    void aFinishedHeatOfEventNine() {
        Race race = new Race();
        race.setId(5L);
        race.setEventClassId(7L);
        race.setRoundId(3L);
        EventClass eventClass = new EventClass();
        eventClass.setEventId(9L);
        when(races.findById(5L)).thenReturn(Optional.of(race));
        when(eventClasses.getOrThrow(7L)).thenReturn(eventClass);
        roundIs(RoundType.QUALIFIER);
        when(pages.choices()).thenReturn(new BoardPageCatalog.Choices(List.of("http://10.0.0.5:8080/"), List.of()));
        screensAre(overview(1L, null, null), overview(2L, null, null));
        when(controls.show(any(), any(), any(), anyInt(), any())).thenAnswer(i ->
                ((List<Long>) i.getArgument(1)).stream()
                        .map(id -> new ScreenActionResult(id, "s" + id, "Screen " + id, true, null)).toList());
    }

    private void roundIs(RoundType type) {
        Round round = new Round();
        round.setType(type);
        when(rounds.getOrThrow(3L)).thenReturn(round);
    }

    private void heatResults(boolean enabled, boolean qualifying, boolean finals, int before, List<Long> screenIds) {
        when(settings.get()).thenReturn(new MessageSettings(List.of(), new MessageSettings.Hooks(false, null, false, null,
                null, new MessageSettings.HeatResults(enabled, qualifying, finals, 0, before, 5, screenIds))));
    }

    private static ScreenOverview overview(long id, ViewerStatus.ShowOverride override, dev.monkeypatch.rctiming.screens.viewer.ViewerMessage message) {
        Screen screen = new Screen();
        screen.setId(id);
        ViewerStatus status = new ViewerStatus("s" + id, 1.0, 1.0, "playing", false, 0, null, override, null, null, null,
                message, null);
        return new ScreenOverview(screen, new ScreenState(ScreenState.Connection.ONLINE, status, NOW, null, 0.0, false,
                List.of(), List.of()), null);
    }

    private void screensAre(ScreenOverview... overviews) {
        when(controls.overview()).thenReturn(List.of(overviews));
    }

    @Test
    void theResultsGoUpOnEveryScreenWhenAQualifyingHeatFinishesAndTheHookIsOn() {
        heatResults(true, true, true, 2, List.of());

        hook.noteFinished(5L);
        hook.show(9L, 5L);

        verify(controls).show(any(), eq(List.of(1L, 2L)), eq(URL), eq(300), any());
    }

    @Test
    void nothingGoesUpWhenTheHookIsOff() {
        heatResults(false, true, true, 2, List.of());

        hook.noteFinished(5L);
        hook.show(9L, 5L);

        verify(controls, never()).show(any(), any(), any(), anyInt(), any());
    }

    @Test
    void aPracticeHeatNeverShowsAndAFinalOnlyWhenFinalsIsTicked() {
        heatResults(true, true, false, 2, List.of());
        roundIs(RoundType.PRACTICE);
        hook.noteFinished(5L);
        hook.show(9L, 5L);
        roundIs(RoundType.FINAL);
        hook.noteFinished(5L);
        hook.show(9L, 5L);

        verify(controls, never()).show(any(), any(), any(), anyInt(), any());
    }

    @Test
    void onlyThePickedScreensGetIt() {
        heatResults(true, true, true, 2, List.of(2L));

        hook.noteFinished(5L);
        hook.show(9L, 5L);

        verify(controls).show(any(), eq(List.of(2L)), eq(URL), anyInt(), any());
    }

    @Test
    void aScreenShowingAnOfficialsPageOrMessageIsLeftAlone() {
        heatResults(true, true, true, 2, List.of());
        screensAre(overview(1L, new ViewerStatus.ShowOverride("http://x/", null), null),
                overview(2L, null, null));

        hook.noteFinished(5L);
        hook.show(9L, 5L);

        verify(controls).show(any(), eq(List.of(2L)), any(), anyInt(), any());
    }

    @Test
    void theNextHeatBeingCalledStopsResultsThatHaveNotGoneUpYet() {
        heatResults(true, true, true, 2, List.of());

        hook.noteFinished(5L);
        hook.nextHeatCalled(5L);
        hook.show(9L, 5L);

        verify(controls, never()).show(any(), any(), any(), anyInt(), any());
    }

    @Test
    void theNextHeatBeingCalledTakesDownResultsStillOnScreen() {
        heatResults(true, true, true, 2, List.of());
        hook.noteFinished(5L);
        hook.show(9L, 5L);
        screensAre(overview(1L, new ViewerStatus.ShowOverride(URL, null), null),
                overview(2L, new ViewerStatus.ShowOverride("http://someone-elses/", null), null));

        hook.nextHeatCalled(5L);

        verify(controls).clearShow(any(), eq(List.of(1L)));
    }

    @Test
    void theyComeDownTheConfiguredMinutesBeforeTheNextHeatIsDue() {
        heatResults(true, true, true, 2, List.of());
        hook.noteFinished(5L);
        hook.show(9L, 5L);
        screensAre(overview(1L, new ViewerStatus.ShowOverride(URL, null), null),
                overview(2L, new ViewerStatus.ShowOverride(URL, null), null));
        when(autoRun.boardView(9L)).thenReturn(Optional.of(new AutoRunService.BoardView(
                AutoRunService.Phase.WAITING, null, NOW.plusSeconds(4 * 60), NOW)));

        now.set(NOW.plusSeconds(110));
        hook.endDue();
        verify(controls, never()).clearShow(any(), any());

        now.set(NOW.plusSeconds(130));
        hook.endDue();
        verify(controls).clearShow(any(), eq(List.of(1L, 2L)));
    }

    @Test
    void aSecondHeatShowingOnOtherScreensKeepsTheFirstOnesToBeTakenDownToo() {
        heatResults(true, true, true, 2, List.of());
        hook.noteFinished(5L);
        screensAre(overview(1L, null, null));
        hook.show(9L, 5L);
        screensAre(overview(2L, null, null));
        hook.show(9L, 5L);
        screensAre(overview(1L, new ViewerStatus.ShowOverride(URL, null), null),
                overview(2L, new ViewerStatus.ShowOverride(URL, null), null));

        hook.nextHeatCalled(5L);

        verify(controls).clearShow(any(), eq(List.of(1L, 2L)));
    }
}
