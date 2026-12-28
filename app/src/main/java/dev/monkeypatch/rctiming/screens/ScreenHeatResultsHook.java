package dev.monkeypatch.rctiming.screens;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.round.AutoRunService;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Shows a finished heat's results on the screens and takes them down again (screen heat results, off until an official
 * switches it on in the message settings). When a qualifying heat or a final finishes (practice never does) and its kind
 * is ticked, the existing Results board goes up on the chosen screens as a temporary page after a short pause. It comes
 * down at the first of: the minutes before the next heat is due that the settings give (auto run knows when that is;
 * without auto run this rule never fires), the next heat being called to the grid or started, or the longest time,
 * which the screen enforces itself by being sent that duration.
 *
 * <p>A screen that already shows a temporary page or a message is left alone, and the page is only cleared on a screen
 * that is still showing this address, so an official's own page or message is never wiped. Listeners run after the
 * race command commits and only queue work; one scheduler thread does it, so a dead screen never slows race control and
 * a failure is logged, never thrown back. A screen's status can be a few seconds old, so a page an official puts up in
 * the last moments before the results can still be replaced; the page the screen reports is compared by address when
 * clearing, and the screen's own timer ends the results if a clear fails. Any heat of the event being called to the grid
 * or started (a practice heat, another class, the next qualifying heat) ends the results, since the event has moved on;
 * a restart publishes no event, so results stay up until the longest time. Calls to the screens are audited as the system user by
 * {@link ScreenControlService}. Times come from the injected {@link Clock}.
 */
@Component
public class ScreenHeatResultsHook {

    private static final Logger log = LoggerFactory.getLogger(ScreenHeatResultsHook.class);
    private static final Actor ACTOR = Actor.system("screen-heat-results");
    /** How often the shown results are checked against the next heat's start time, in seconds. */
    private static final long CHECK_EVERY_SECONDS = 5;

    private final MessageSettingsService settings;
    private final ScreenControlService controls;
    private final BoardPageCatalog pages;
    private final AutoRunService autoRun;
    private final RaceRepository races;
    private final EventClassRepository eventClasses;
    private final RoundRepository rounds;
    private final Clock clock;
    /** The heat that finished last in each event and has not yet been followed by a grid call or start. */
    private final Map<Long, Long> lastFinished = new ConcurrentHashMap<>();
    /** The results now on screens, by event. */
    private final Map<Long, Showing> showing = new ConcurrentHashMap<>();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            r -> Thread.ofPlatform().daemon().name("screen-heat-results").unstarted(r));

    /** One event's results on screens: the page, the screens it reached, and when it is due down. */
    record Showing(String url, List<Long> screenIds, Instant shownAt, Duration max, int beforeNextMinutes) {
    }

    @Autowired
    public ScreenHeatResultsHook(MessageSettingsService settings, ScreenControlService controls, BoardPageCatalog pages,
                                 AutoRunService autoRun, RaceRepository races, EventClassRepository eventClasses,
                                 RoundRepository rounds) {
        this(settings, controls, pages, autoRun, races, eventClasses, rounds, Clock.systemUTC());
    }

    /** Starts the five-second check of the shown results against the next heat's start time. */
    @PostConstruct
    void start() {
        worker.scheduleWithFixedDelay(() -> guarded("check", this::endDue), CHECK_EVERY_SECONDS, CHECK_EVERY_SECONDS,
                TimeUnit.SECONDS);
    }

    ScreenHeatResultsHook(MessageSettingsService settings, ScreenControlService controls, BoardPageCatalog pages,
                          AutoRunService autoRun, RaceRepository races, EventClassRepository eventClasses,
                          RoundRepository rounds, Clock clock) {
        this.settings = settings;
        this.controls = controls;
        this.pages = pages;
        this.autoRun = autoRun;
        this.races = races;
        this.eventClasses = eventClasses;
        this.rounds = rounds;
        this.clock = clock;
    }

    /** A heat finishing starts the show; the next heat reaching the grid or running ends it. After the commit. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRaceStatusChanged(RaceStatusChangedEvent event) {
        long raceId = event.getRaceId();
        RaceStatus status = event.getNewStatus();
        if (status == RaceStatus.FINISHED) {
            queue("results", () -> scheduleShow(raceId));
        } else if (status == RaceStatus.GRID || status == RaceStatus.RUNNING) {
            queue("take-down", () -> nextHeatCalled(raceId));
        }
    }

    /** Runs the task on the worker thread; a refused task (the app is shutting down) is logged, never thrown. */
    private void queue(String what, Runnable task) {
        try {
            worker.execute(() -> guarded(what, task));
        } catch (RuntimeException e) {
            log.warn("Could not queue the heat {} on the screens: {}", what, e.getMessage());
        }
    }

    /** Queues the finished heat's page after the pause, when the hook is on for its kind. */
    void scheduleShow(long raceId) {
        MessageSettings.HeatResults heat = settings.get().hooks().heatResults();
        Long eventId = noteFinished(raceId);
        if (eventId != null) {
            int pause = heat.pauseSeconds();
            worker.schedule(() -> guarded("results", () -> show(eventId, raceId)), pause, TimeUnit.SECONDS);
        }
    }

    /** Remembers the finished heat as its event's latest; the event id, or null when the hook is off for this heat. */
    Long noteFinished(long raceId) {
        MessageSettings.HeatResults heat = settings.get().hooks().heatResults();
        if (!heat.enabled()) {
            return null;
        }
        Race race = races.findById(raceId).orElse(null);
        if (race == null || !wanted(heat, race)) {
            return null;
        }
        long eventId = eventClasses.getOrThrow(race.getEventClassId()).getEventId();
        lastFinished.put(eventId, raceId);
        return eventId;
    }

    private boolean wanted(MessageSettings.HeatResults heat, Race race) {
        RoundType type = rounds.getOrThrow(race.getRoundId()).getType();
        return (type == RoundType.QUALIFIER && heat.qualifying()) || (type == RoundType.FINAL && heat.finals());
    }

    /**
     * Puts the Results board up on the chosen screens that have nothing of an official's on them, unless another heat has
     * been called since this one finished.
     */
    void show(long eventId, long raceId) {
        MessageSettings.HeatResults heat = settings.get().hooks().heatResults();
        if (!heat.enabled() || !Long.valueOf(raceId).equals(lastFinished.get(eventId))) {
            return;
        }
        List<String> bases = pages.choices().baseUrls();
        if (bases.isEmpty()) {
            log.warn("No address the screens can reach is known yet, so the heat results were not shown");
            return;
        }
        String url = bases.get(0) + "boards/results?event=" + eventId;
        List<Long> free = controls.overview().stream()
                .filter(o -> heat.screenIds().isEmpty() || heat.screenIds().contains(o.screen().getId()))
                .filter(o -> isFree(o.state()))
                .map(o -> o.screen().getId()).toList();
        if (free.isEmpty()) {
            return;
        }
        Duration max = Duration.ofMinutes(heat.maxMinutes());
        List<ScreenActionResult> results = controls.show(ACTOR, free, url, (int) max.toSeconds(), "Heat results");
        List<Long> reached = results.stream().filter(ScreenActionResult::ok).map(ScreenActionResult::id).toList();
        // Another class's heat of the same event may already have results up on other screens: keep those too
        showing.merge(eventId, new Showing(url, reached, clock.instant(), max, heat.beforeNextMinutes()),
                (old, now) -> new Showing(url, java.util.stream.Stream.concat(old.screenIds().stream(),
                        now.screenIds().stream()).distinct().toList(), now.shownAt(), now.max(), now.beforeNextMinutes()));
        log.info("Showed the results of race {} on {} screen(s), {} failed", raceId, reached.size(),
                results.size() - reached.size());
    }

    /** True when the screen is reachable and shows no temporary page and no message. */
    private static boolean isFree(ScreenState state) {
        return state.connection() == ScreenState.Connection.ONLINE && state.status() != null
                && state.status().override() == null && state.status().message() == null;
    }

    /** The next heat of the event was called to the grid or started: the results are done. */
    void nextHeatCalled(long raceId) {
        Race race = races.findById(raceId).orElse(null);
        if (race == null) {
            return;
        }
        long eventId = eventClasses.getOrThrow(race.getEventClassId()).getEventId();
        lastFinished.remove(eventId);
        take(eventId);
    }

    /** Takes down any results whose next heat is now within the configured minutes, or whose time is up. */
    void endDue() {
        Instant now = clock.instant();
        showing.forEach((eventId, s) -> {
            if (!now.isBefore(s.shownAt().plus(s.max()))) {
                showing.remove(eventId, s);
                return;
            }
            if (s.beforeNextMinutes() > 0 && autoRun.boardView(eventId)
                    .filter(v -> v.startAt() != null)
                    .filter(v -> !now.isBefore(v.startAt().minus(Duration.ofMinutes(s.beforeNextMinutes()))))
                    .isPresent()) {
                take(eventId);
            }
        });
    }

    /** Clears the temporary page on the screens that are still showing the results, and forgets them. */
    private void take(long eventId) {
        Showing s = showing.remove(eventId);
        if (s == null) {
            return;
        }
        List<Long> ours = controls.overview().stream()
                .filter(o -> s.screenIds().contains(o.screen().getId()))
                .filter(o -> o.state().status() != null && o.state().status().override() != null
                        && s.url().equals(o.state().status().override().url()))
                .map(o -> o.screen().getId()).toList();
        if (!ours.isEmpty()) {
            long failed = controls.clearShow(ACTOR, ours).stream().filter(r -> !r.ok()).count();
            log.info("Took the heat results off {} screen(s) for event {}, {} failed (the screen's own timer still ends it)",
                    ours.size(), eventId, failed);
        }
    }

    private void guarded(String what, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            log.warn("The heat {} on the screens did not go as planned: {}", what, e.getMessage(), e);
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
