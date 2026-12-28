package dev.monkeypatch.rctiming.screens;

import dev.monkeypatch.rctiming.domain.round.AutoRunService;
import dev.monkeypatch.rctiming.domain.sponsor.Sponsor;
import dev.monkeypatch.rctiming.query.boards.BoardQuery;
import dev.monkeypatch.rctiming.query.boards.BoardQuery.DayProgress;
import dev.monkeypatch.rctiming.query.boards.EventBoardService;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.screens.viewer.ViewerStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The sponsors page on the screens when racing is quiet: off by default, going up and down with racing, never wiping anything. */
class ScreenSponsorsHookTest {

    private static final String URL = "http://10.0.0.5:8080/boards/sponsors?event=9&seconds=8&auto=1";
    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");

    private final MessageSettingsService settings = mock(MessageSettingsService.class);
    private final ScreenControlService controls = mock(ScreenControlService.class);
    private final BoardPageCatalog pages = mock(BoardPageCatalog.class);
    private final AutoRunService autoRun = mock(AutoRunService.class);
    private final BoardQuery boardQuery = mock(BoardQuery.class);
    private final EventBoardService boards = mock(EventBoardService.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
    private final Clock clock = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private final ScreenSponsorsHook hook = new ScreenSponsorsHook(settings, controls, pages, autoRun, boardQuery, boards,
            mock(RaceRepository.class), mock(EventClassRepository.class), clock);

    @BeforeEach
    void eventNineHasSponsorsAndTwoIdleScreens() {
        when(boardQuery.resolveEvent(null)).thenReturn(Optional.of(new BoardQuery.BoardEvent(9L, "Club day")));
        doReturn(List.of(mock(Sponsor.class))).when(boards).sponsorsPageList(9L);
        when(pages.choices()).thenReturn(new BoardPageCatalog.Choices(List.of("http://10.0.0.5:8080/"), List.of()));
        screensAre(overview(1L, null, null), overview(2L, null, null));
        when(controls.show(any(), any(), any(), anyInt(), any())).thenAnswer(i ->
                ((List<Long>) i.getArgument(1)).stream()
                        .map(id -> new ScreenActionResult(id, "s" + id, "Screen " + id, true, null)).toList());
        on(true, true, true, true, 5, 1, List.of());
        progress(DayProgress.BEFORE);
        when(autoRun.boardView(9L)).thenReturn(Optional.empty());
    }

    private void on(boolean enabled, boolean held, boolean dayEnds, boolean longGap, int gap, int before, List<Long> ids) {
        when(settings.get()).thenReturn(new MessageSettings(List.of(), new MessageSettings.Hooks(false, null, false, null,
                null, null, new MessageSettings.Sponsors(enabled, held, dayEnds, longGap, gap, 8, false, before, ids))));
    }

    private void progress(DayProgress p) {
        when(boardQuery.dayProgress(9L)).thenReturn(p);
    }

    private void autoRunIs(AutoRunService.Phase phase, Duration untilStart) {
        when(autoRun.boardView(9L)).thenReturn(Optional.of(new AutoRunService.BoardView(phase, null,
                untilStart == null ? null : NOW.plus(untilStart), NOW)));
    }

    private static ScreenOverview overview(long id, ViewerStatus.ShowOverride override,
                                           dev.monkeypatch.rctiming.screens.viewer.ViewerMessage message) {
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
    void theSponsorsGoUpBeforeTheFirstHeatWhenTheHookIsOn() {
        hook.evaluate();

        verify(controls).show(any(), eq(List.of(1L, 2L)), eq(URL), anyInt(), any());
    }

    @Test
    void nothingGoesUpWhenTheHookIsOff() {
        on(false, true, true, true, 5, 1, List.of());

        hook.evaluate();

        verify(controls, never()).show(any(), any(), any(), anyInt(), any());
    }

    @Test
    void nothingGoesUpWhileAHeatIsOnTheGridOrRunningOrTheEventHasNoSponsors() {
        progress(DayProgress.ACTIVE);
        hook.evaluate();
        progress(DayProgress.BEFORE);
        doReturn(List.of()).when(boards).sponsorsPageList(9L);
        hook.evaluate();

        verify(controls, never()).show(any(), any(), any(), anyInt(), any());
    }

    @Test
    void heldRacingIsQuietOnlyWhenTheHeldTickIsOn() {
        progress(DayProgress.BETWEEN);
        autoRunIs(AutoRunService.Phase.HELD, null);

        assertThat(hook.quiet(9L, MessageSettings.Sponsors.defaults())).isTrue();
        assertThat(hook.quiet(9L, new MessageSettings.Sponsors(true, false, true, true, 5, 8, false, 1, List.of()))).isFalse();
    }

    @Test
    void aWaitIsQuietOnlyWhenLongerThanTheGapAndNotWithinTheMinutesBeforeTheNextHeat() {
        progress(DayProgress.BETWEEN);
        var s = MessageSettings.Sponsors.defaults();

        autoRunIs(AutoRunService.Phase.WAITING, Duration.ofMinutes(12));
        assertThat(hook.quiet(9L, s)).isTrue();
        autoRunIs(AutoRunService.Phase.WAITING, Duration.ofMinutes(4));
        assertThat(hook.quiet(9L, s)).isFalse();
        autoRunIs(AutoRunService.Phase.WAITING, Duration.ofSeconds(50));
        assertThat(hook.quiet(9L, new MessageSettings.Sponsors(true, true, true, true, 0 + 1, 8, false, 1, List.of()))).isFalse();
    }

    @Test
    void withoutAutoRunABetweenHeatsGapIsNeverQuiet() {
        progress(DayProgress.BETWEEN);

        assertThat(hook.quiet(9L, MessageSettings.Sponsors.defaults())).isFalse();
    }

    @Test
    void theEndOfTheDayIsQuietWhenDayEndsIsTicked() {
        progress(DayProgress.AFTER);

        assertThat(hook.quiet(9L, MessageSettings.Sponsors.defaults())).isTrue();
        assertThat(hook.quiet(9L, new MessageSettings.Sponsors(true, true, false, true, 5, 8, false, 1, List.of()))).isFalse();
    }

    @Test
    void screensWithAMessageOrAnotherPageAreLeftAlone() {
        screensAre(overview(1L, new ViewerStatus.ShowOverride("http://x/", null), null),
                overview(2L, null, new dev.monkeypatch.rctiming.screens.viewer.ViewerMessage("Hold", null, "hold", "info", null, null)),
                overview(3L, null, null));

        hook.evaluate();

        verify(controls).show(any(), eq(List.of(3L)), eq(URL), anyInt(), any());
    }

    @Test
    void onlyTheChosenScreensGetIt() {
        on(true, true, true, true, 5, 1, List.of(2L));

        hook.evaluate();

        verify(controls).show(any(), eq(List.of(2L)), eq(URL), anyInt(), any());
    }

    @Test
    void whenRacingPicksUpItIsClearedOnlyFromScreensStillShowingIt() {
        hook.evaluate();
        screensAre(overview(1L, new ViewerStatus.ShowOverride(URL, null), null),
                overview(2L, new ViewerStatus.ShowOverride("http://someone-elses/", null), null));
        progress(DayProgress.ACTIVE);

        hook.evaluate();

        verify(controls).clearShow(any(), eq(List.of(1L)));
    }

    @Test
    void aScreenAnOfficialClearedIsNotGivenThePageAgainThisQuietTime() {
        hook.evaluate();
        screensAre(overview(1L, null, null), overview(2L, new ViewerStatus.ShowOverride(URL, null), null));

        hook.evaluate();
        hook.evaluate();

        verify(controls).show(any(), eq(List.of(1L, 2L)), any(), anyInt(), any());
        verify(controls, never()).show(any(), eq(List.of(1L)), any(), anyInt(), any());
    }

    @Test
    void aScreenThatLostThePageToHeatResultsGetsItBackWhenIdleAndStillQuiet() {
        hook.evaluate();
        screensAre(overview(1L, new ViewerStatus.ShowOverride("http://10.0.0.5:8080/boards/results?event=9", null), null),
                overview(2L, new ViewerStatus.ShowOverride(URL, null), null));
        hook.evaluate();
        screensAre(overview(1L, null, null), overview(2L, new ViewerStatus.ShowOverride(URL, null), null));

        hook.evaluate();

        verify(controls).show(any(), eq(List.of(1L)), eq(URL), anyInt(), any());
    }

    @Test
    void aSettingsChangeMidQuietTakesTheOldPageOffBeforeShowingTheNewOne() {
        hook.evaluate();
        screensAre(overview(1L, new ViewerStatus.ShowOverride(URL, null), null),
                overview(2L, new ViewerStatus.ShowOverride(URL, null), null));
        when(settings.get()).thenReturn(new MessageSettings(List.of(), new MessageSettings.Hooks(false, null, false, null,
                null, null, new MessageSettings.Sponsors(true, true, true, true, 5, 8, true, 1, List.of()))));

        hook.evaluate();

        verify(controls).clearShow(any(), eq(List.of(1L, 2L)));
    }

    @Test
    void aScreenUntickedWhileTheSponsorsAreUpIsCleared() {
        hook.evaluate();
        screensAre(overview(1L, new ViewerStatus.ShowOverride(URL, null), null),
                overview(2L, new ViewerStatus.ShowOverride(URL, null), null));
        on(true, true, true, true, 5, 1, List.of(2L));

        hook.evaluate();

        verify(controls).clearShow(any(), eq(List.of(1L)));
    }

    @Test
    void anOfficialsOwnSponsorsPageIsNotReplacedByHeatResults() {
        var own = overview(1L, new ViewerStatus.ShowOverride("http://10.0.0.5:8080/boards/sponsors?event=9", null), null);

        assertThat(ScreenOccupancy.freeForResults(own.state())).isFalse();
    }

    @Test
    void theHeatResultsOutrankTheSponsorsPageButNotAMessage() {
        var sponsorsUp = new ViewerStatus.ShowOverride(URL, null);
        var onSponsors = overview(1L, sponsorsUp, null);
        var withMessage = overview(2L, sponsorsUp,
                new dev.monkeypatch.rctiming.screens.viewer.ViewerMessage("Hold", null, "hold", "info", null, null));
        var official = overview(3L, new ViewerStatus.ShowOverride("http://x/", null), null);

        assertThat(ScreenOccupancy.freeForResults(onSponsors.state())).isTrue();
        assertThat(ScreenOccupancy.freeForResults(withMessage.state())).isFalse();
        assertThat(ScreenOccupancy.freeForResults(official.state())).isFalse();
        assertThat(ScreenOccupancy.freeForSponsors(onSponsors.state())).isFalse();
    }
}
