package dev.monkeypatch.rctiming.screens;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.domain.round.AutoRunService;
import dev.monkeypatch.rctiming.query.boards.BoardQuery;
import dev.monkeypatch.rctiming.query.boards.BoardQuery.DayProgress;
import dev.monkeypatch.rctiming.query.boards.EventBoardService;
import dev.monkeypatch.rctiming.screens.viewer.ViewerStatus;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Puts the Sponsors board on the screens when racing is quiet and takes it down when racing picks up (screen sponsors,
 * off until an official switches it on in the message settings). "Quiet" is, by the settings: racing held (auto run
 * holding, such as between qualifying and finals), before the first heat or after the last heat of the event the boards
 * follow (the event on track, else the latest in progress), or a wait of more than the long-gap minutes for the next heat
 * (auto run knows when that is). It is never quiet while a heat is on the grid, running or stopped, within the
 * minutes-before-next-heat of auto run's next start, when the event has no sponsors to show (the event's own, else the
 * default overlay theme's), or in the settle time after a heat finishes, which leaves room for the heat results.
 *
 * <p>Every five seconds, and when a heat is called to the grid or started, one worker thread decides whether it is
 * quiet. It goes up as a temporary page only on a chosen screen that is idle ({@link ScreenOccupancy}), so an official's
 * page or message is never replaced, and heat results replace it. A screen it was on that now shows something else gets
 * the page back when it is idle again while the quiet time lasts; a screen that went idle on its own (an official cleared
 * the page, or the screen's own timer ended it) is not given it again until the next quiet time. The page is cleared only
 * on a screen still showing this address. Listeners run after the race command commits and only queue work, so a dead
 * screen never slows race control and a failure is logged, never thrown back. Calls to the screens are audited as the
 * system user by {@link ScreenControlService}. Times come from the injected {@link Clock}.
 */
@Component
public class ScreenSponsorsHook {

    private static final Logger log = LoggerFactory.getLogger(ScreenSponsorsHook.class);
    private static final Actor ACTOR = Actor.system("screen-sponsors");
    private static final long CHECK_EVERY_SECONDS = 5;
    /** The longest a screen keeps the page without being told again, so a stopped app cannot leave it up. */
    static final Duration SCREEN_MAX = Duration.ofHours(2);
    /** Quiet only starts this long after a heat finishes, or its results pause if that is longer, so results go first. */
    static final Duration SETTLE = Duration.ofSeconds(30);

    private enum Mark { SHOWN, CLEARED }

    /** The page now up for one event: its address and what each screen it reached has done since. */
    private record Showing(long eventId, String url, Map<Long, Mark> screens) {
    }

    private final MessageSettingsService settings;
    private final ScreenControlService controls;
    private final BoardPageCatalog pages;
    private final AutoRunService autoRun;
    private final BoardQuery boardQuery;
    private final EventBoardService boards;
    private final RaceRepository races;
    private final EventClassRepository eventClasses;
    private final Clock clock;
    private final Map<Long, Instant> lastFinished = new ConcurrentHashMap<>();
    private Showing showing;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            r -> Thread.ofPlatform().daemon().name("screen-sponsors").unstarted(r));

    @Autowired
    public ScreenSponsorsHook(MessageSettingsService settings, ScreenControlService controls, BoardPageCatalog pages,
                              AutoRunService autoRun, BoardQuery boardQuery, EventBoardService boards,
                              RaceRepository races, EventClassRepository eventClasses) {
        this(settings, controls, pages, autoRun, boardQuery, boards, races, eventClasses, Clock.systemUTC());
    }

    ScreenSponsorsHook(MessageSettingsService settings, ScreenControlService controls, BoardPageCatalog pages,
                       AutoRunService autoRun, BoardQuery boardQuery, EventBoardService boards, RaceRepository races,
                       EventClassRepository eventClasses, Clock clock) {
        this.settings = settings;
        this.controls = controls;
        this.pages = pages;
        this.autoRun = autoRun;
        this.boardQuery = boardQuery;
        this.boards = boards;
        this.races = races;
        this.eventClasses = eventClasses;
        this.clock = clock;
    }

    /** Starts the five-second check. */
    @PostConstruct
    void start() {
        worker.scheduleWithFixedDelay(() -> guarded(this::evaluate), CHECK_EVERY_SECONDS, CHECK_EVERY_SECONDS,
                TimeUnit.SECONDS);
    }

    /** A heat finishing starts the settle time; one reaching the grid or running ends the quiet. After the commit. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRaceStatusChanged(RaceStatusChangedEvent event) {
        long raceId = event.getRaceId();
        RaceStatus status = event.getNewStatus();
        if (status != RaceStatus.FINISHED && status != RaceStatus.GRID && status != RaceStatus.RUNNING) {
            return;
        }
        try {
            if (status == RaceStatus.FINISHED) {
                // Noted here, not on the worker, so a tick already due cannot show sponsors inside the settle time
                races.findById(raceId).ifPresent(race ->
                        lastFinished.put(eventClasses.getOrThrow(race.getEventClassId()).getEventId(), clock.instant()));
            } else {
                worker.execute(() -> guarded(this::evaluate));
            }
        } catch (RuntimeException e) {
            log.warn("Could not note the race change for the sponsors: {}", e.getMessage());
        }
    }

    /** Puts the page up, keeps it on its screens, or takes it down, as the settings and the state of racing say. */
    void evaluate() {
        MessageSettings.Sponsors s = settings.get().hooks().sponsors();
        Optional<BoardQuery.BoardEvent> event = s.enabled() ? boardQuery.resolveEvent(null) : Optional.empty();
        if (event.isEmpty() || !quiet(event.get().id(), s)) {
            take();
            return;
        }
        long eventId = event.get().id();
        if (showing != null && showing.eventId() != eventId) {
            take();
        }
        List<String> bases = pages.choices().baseUrls();
        if (bases.isEmpty()) {
            log.warn("No address the screens can reach is known yet, so the sponsors were not shown");
            return;
        }
        // auto=1 marks the page as this hook's, so an official's own Sponsors page (plain address) is not taken for it
        String url = bases.get(0) + "boards/sponsors?event=" + eventId + "&seconds=" + s.secondsEach()
                + (s.grid() ? "&layout=grid" : "") + "&auto=1";
        if (showing != null && !showing.url().equals(url)) {
            take();
        }
        if (showing == null) {
            showing = new Showing(eventId, url, new HashMap<>());
        }
        Showing now = showing;
        List<ScreenOverview> overview = controls.overview();
        dropUnselected(now, s, overview);
        List<Long> free = overview.stream()
                .filter(o -> s.screenIds().isEmpty() || s.screenIds().contains(o.screen().getId()))
                .filter(o -> updateAndCheckFree(now, o))
                .map(o -> o.screen().getId()).toList();
        if (free.isEmpty()) {
            return;
        }
        List<ScreenActionResult> results = controls.show(ACTOR, free, now.url(), (int) SCREEN_MAX.toSeconds(), "Sponsors");
        results.stream().filter(ScreenActionResult::ok).forEach(r -> now.screens().put(r.id(), Mark.SHOWN));
        log.info("Showed the sponsors for event {} on {} screen(s), {} failed", eventId,
                results.stream().filter(ScreenActionResult::ok).count(), results.stream().filter(r -> !r.ok()).count());
    }

    /** Takes the page off screens that were ticked when it went up and have since been unticked. */
    private void dropUnselected(Showing now, MessageSettings.Sponsors s, List<ScreenOverview> overview) {
        if (s.screenIds().isEmpty()) {
            return;
        }
        List<Long> gone = overview.stream().map(o -> o.screen().getId())
                .filter(id -> !s.screenIds().contains(id) && now.screens().get(id) == Mark.SHOWN).toList();
        if (!gone.isEmpty()) {
            controls.clearShow(ACTOR, gone);
            gone.forEach(now.screens()::remove);
        }
    }

    /**
     * Updates what the screen has done since it was given the page, and says whether it should be given it now: it is
     * idle and either has not had it this quiet time or lost it to something stronger that has since gone.
     */
    private static boolean updateAndCheckFree(Showing now, ScreenOverview o) {
        long id = o.screen().getId();
        ScreenState state = o.state();
        Mark mark = now.screens().get(id);
        if (mark == Mark.SHOWN) {
            ViewerStatus status = state.status();
            boolean onOurs = ScreenOccupancy.online(state) && status.override() != null
                    && now.url().equals(status.override().url());
            if (onOurs) {
                return false;
            }
            if (ScreenOccupancy.freeForSponsors(state)) {
                now.screens().put(id, Mark.CLEARED);
            } else {
                now.screens().remove(id);
            }
            return false;
        }
        return mark == null && ScreenOccupancy.freeForSponsors(state);
    }

    /** Whether racing is quiet for the event under the settings (the rules in the class description). */
    boolean quiet(long eventId, MessageSettings.Sponsors s) {
        Instant now = clock.instant();
        DayProgress progress = boardQuery.dayProgress(eventId);
        if (progress == DayProgress.ACTIVE || progress == DayProgress.NONE) {
            return false;
        }
        Instant finished = lastFinished.get(eventId);
        if (finished != null && now.isBefore(finished.plus(settleTime()))) {
            return false;
        }
        Optional<AutoRunService.BoardView> view = autoRun.boardView(eventId);
        Instant startAt = view.filter(v -> v.phase() == AutoRunService.Phase.WAITING).map(AutoRunService.BoardView::startAt)
                .orElse(null);
        Duration remaining = startAt == null ? null : Duration.between(now, startAt);
        if (remaining != null && remaining.compareTo(Duration.ofMinutes(s.beforeNextMinutes())) <= 0) {
            return false;
        }
        boolean quiet;
        if (progress == DayProgress.BEFORE || progress == DayProgress.AFTER) {
            quiet = s.dayEnds();
        } else if (view.filter(v -> v.phase() == AutoRunService.Phase.HELD).isPresent()) {
            quiet = s.whenHeld();
        } else {
            quiet = s.longGap() && remaining != null && remaining.compareTo(Duration.ofMinutes(s.gapMinutes())) > 0;
        }
        return quiet && !boards.sponsorsPageList(eventId).isEmpty();
    }

    /** The settle time: the results pause plus a margin when heat results are on, else {@link #SETTLE}. */
    private Duration settleTime() {
        MessageSettings.HeatResults heat = settings.get().hooks().heatResults();
        return heat.enabled() ? Duration.ofSeconds(Math.max(SETTLE.toSeconds(), heat.pauseSeconds() + 10L)) : SETTLE;
    }

    /** Clears the page on the screens still showing it and forgets the quiet time. */
    private void take() {
        Showing was = showing;
        showing = null;
        if (was == null) {
            return;
        }
        List<Long> ours = controls.overview().stream()
                .filter(o -> was.screens().get(o.screen().getId()) == Mark.SHOWN)
                .filter(o -> ScreenOccupancy.online(o.state()) && o.state().status().override() != null
                        && was.url().equals(o.state().status().override().url()))
                .map(o -> o.screen().getId()).toList();
        if (!ours.isEmpty()) {
            long failed = controls.clearShow(ACTOR, ours).stream().filter(r -> !r.ok()).count();
            log.info("Took the sponsors off {} screen(s), {} failed (the screen's own timer still ends it)", ours.size(),
                    failed);
        }
    }

    private void guarded(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            log.warn("The sponsors on the screens did not go as planned: {}", e.getMessage(), e);
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
