package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings;
import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings.NameStyle;
import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings.Wording;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.competitor.SpeechName;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRestartedEvent;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.domain.racecontrol.RaceControlService;
import dev.monkeypatch.rctiming.persistence.AfterCommit;
import dev.monkeypatch.rctiming.query.racecontrol.GridCallSlotDto;
import dev.monkeypatch.rctiming.query.racecontrol.PreRaceReadinessDto;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderItemDto;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderQuery;
import dev.monkeypatch.rctiming.timing.CarFinishedEvent;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import dev.monkeypatch.rctiming.timing.RaceClockService;
import dev.monkeypatch.rctiming.timing.RaceClockStartedEvent;
import dev.monkeypatch.rctiming.timing.RaceTimeUpEvent;
import dev.monkeypatch.rctiming.timing.dto.RaceClockDto;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;

/**
 * Decides what the announcer says and when, and publishes it as {@link AnnouncerCue}s on
 * {@code /topic/race/{id}/audio} (#968), so the browser only plays them and another client can follow the same
 * schedule. It covers the grid call, the start horn and "go", each driver's call in a stagger start, the end-of-race
 * countdown, the final beeps and "time", stop and resume, the finish horn and line (or the abandon line), each car as
 * it takes the flag, and the next race with its marshals. The running order and auto run's lines are sent by their own
 * services.
 * <p>
 * Race commands arrive as {@link RaceStatusChangedEvent}s, handled after the commit so a command that rolls back says
 * nothing. Timed cues run on the {@link TaskScheduler}'s threads and are cancelled when the race stops or finishes;
 * the countdown is worked out from the server's race clock, so stoppages are allowed for. Car finishes arrive as
 * {@link CarFinishedEvent}s from the timing side. Nothing here writes to the database; a cue that fails is logged and
 * the race goes on. Wording, switches and tuning are read from the club's audio settings each time, so a change
 * applies to the next call.
 */
@Service
public class AnnouncerCueService {

    private static final Logger log = LoggerFactory.getLogger(AnnouncerCueService.class);

    /** How long after the finish line the next race is called. */
    static final Duration NEXT_RACE_DELAY = Duration.ofSeconds(4);

    private final ClubProfileService clubProfileService;
    private final LiveTimingHub liveTimingHub;
    private final RaceControlService raceControlService;
    private final RaceRepository raceRepository;
    private final RaceClockService raceClockService;
    private final RunOrderQuery runOrderQuery;
    private final TaskScheduler scheduler;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    /** The last status seen for each race, to tell a resume from a start. */
    private final Map<Long, RaceStatus> lastStatus = new ConcurrentHashMap<>();
    /** Each race's drivers as called to the grid, for the car-finish call. */
    private final Map<Long, List<GridCallSlotDto>> gridCalls = new ConcurrentHashMap<>();
    /** The timed cues waiting to fire for each race, cancelled when it stops or finishes. */
    private final Map<Long, List<ScheduledFuture<?>>> pending = new ConcurrentHashMap<>();
    /**
     * The end-of-time timers of each race (countdown, beeps, time up), kept apart from {@link #pending} so they can
     * be set again, when a rolling start's clock begins, without dropping the stagger calls.
     */
    private final Map<Long, List<ScheduledFuture<?>>> endTimers = new ConcurrentHashMap<>();
    /** Held while end timers are set or dropped, so the start, a first car crossing and a stop cannot interleave. */
    private final Object timerLock = new Object();
    /**
     * The timed races whose horn has already sounded at the end of their time, so the finish does not sound it again:
     * one horn for the end of a heat, not one at zero and another when the last car crosses.
     */
    private final Set<Long> timeUpHornSounded = ConcurrentHashMap.newKeySet();
    /** Held while deciding whether the end-of-time horn has sounded, so a finish and the time-up cannot both sound it. */
    private final Object hornLock = new Object();

    @Autowired
    public AnnouncerCueService(ClubProfileService clubProfileService, LiveTimingHub liveTimingHub,
                               RaceControlService raceControlService, RaceRepository raceRepository,
                               RaceClockService raceClockService, RunOrderQuery runOrderQuery,
                               ApplicationEventPublisher eventPublisher) {
        this(clubProfileService, liveTimingHub, raceControlService, raceRepository, raceClockService, runOrderQuery,
                ownScheduler(), Clock.systemUTC(), eventPublisher);
    }

    /**
     * The service's own threads, not the shared scheduler's, so a long scheduled job (a backup, say) never holds back
     * a countdown call.
     */
    private static ThreadPoolTaskScheduler ownScheduler() {
        ThreadPoolTaskScheduler own = new ThreadPoolTaskScheduler();
        own.setPoolSize(2);
        own.setThreadNamePrefix("announcer-cues-");
        own.setDaemon(true);
        own.initialize();
        return own;
    }

    /** Stops the cue threads at shutdown. */
    @PreDestroy
    void shutdown() {
        if (scheduler instanceof ThreadPoolTaskScheduler own) {
            own.shutdown();
        }
    }

    AnnouncerCueService(ClubProfileService clubProfileService, LiveTimingHub liveTimingHub,
                        RaceControlService raceControlService, RaceRepository raceRepository,
                        RaceClockService raceClockService, RunOrderQuery runOrderQuery, TaskScheduler scheduler,
                        Clock clock, ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
        this.clubProfileService = clubProfileService;
        this.liveTimingHub = liveTimingHub;
        this.raceControlService = raceControlService;
        this.raceRepository = raceRepository;
        this.raceClockService = raceClockService;
        this.runOrderQuery = runOrderQuery;
        this.scheduler = scheduler;
        this.clock = clock;
    }

    /**
     * Turns a race command into its calls. Runs in the command's transaction, but only acts after it commits.
     */
    @EventListener
    public void onRaceStatusChanged(RaceStatusChangedEvent event) {
        AfterCommit.run(() -> {
            try {
                handle(event.getRaceId(), event.getNewStatus());
            } catch (RuntimeException e) {
                log.warn("Could not announce race {} moving to {}", event.getRaceId(), event.getNewStatus(), e);
            }
        });
    }

    /**
     * A car has taken the flag: calls its number and name as the grid call said them. Runs on the timing thread or a
     * request thread and sends at once. Only a running or finished race is called, and only if the club has the call on.
     */
    @EventListener
    public void onCarFinished(CarFinishedEvent event) {
        try {
            ClubAudioSettings settings = clubProfileService.audioSettings();
            if (!settings.announceCarFinish()) {
                return;
            }
            GridCallSlotDto slot = gridCallsOf(event.raceId()).stream()
                    .filter(g -> g.entryId() == event.entryId()).findFirst().orElse(null);
            if (slot == null) {
                return;
            }
            List<String> everyone = gridCallsOf(event.raceId()).stream()
                    .map(AnnouncerCueService::spokenName).toList();
            NameStyle style = settings.tuning().voice().nameStyle("carFinish", false);
            String text = carFinishText(settings, style, slot, everyone);
            send(event.raceId(), "carFinish", text, "car-finish-" + event.entryId(), "carFinish", null, null);
        } catch (RuntimeException e) {
            log.warn("Could not announce car {} finishing race {}", event.entryId(), event.raceId(), e);
        }
    }

    /**
     * A race put back to pending: drops what was waiting for the run that was thrown away, so no time-up, countdown
     * or beep fires for it (#1066). The restart publishes no status event, so the next grid call starts afresh. Acts
     * after the restart commits, so a rolled-back restart leaves a running race's timers alone.
     */
    @EventListener
    public void onRaceRestarted(RaceRestartedEvent event) {
        AfterCommit.run(() -> {
            synchronized (timerLock) {
                lastStatus.remove(event.raceId());
                cancel(event.raceId());
            }
            timeUpHornSounded.remove(event.raceId());
        });
    }

    /**
     * The clock of a rolling-start race has started, on its first car crossing: sets the end-of-time timers from the
     * clock now it is counting (#1066). The crossing arrives on the timing thread or a request thread (a hand-counted
     * lap), so the work is handed to the announcer's own scheduler: it reads the race's plan and the club's settings
     * from the database and must not hold up lap handling.
     */
    @EventListener
    public void onClockStarted(RaceClockStartedEvent event) {
        scheduler.schedule(() -> {
            try {
                armEndOfRace(event.raceId(), clubProfileService.audioSettings());
            } catch (RuntimeException e) {
                log.warn("Could not set the end of time for race {}", event.raceId(), e);
            }
        }, clock.instant());
    }

    /**
     * Sets the end-of-time timers of a race that is running, replacing any already set, under one lock with the stop
     * and restart that drop them. Called for a start, a resume and a rolling start's first car, which can race one
     * another; only the last call's timers stay, and none are set for a race that is no longer running.
     */
    private void armEndOfRace(long raceId, ClubAudioSettings settings) {
        synchronized (timerLock) {
            if (lastStatus.get(raceId) != RaceStatus.RUNNING) {
                return;
            }
            dropEndTimers(raceId);
            scheduleEndOfRace(raceId, settings);
        }
    }

    private void handle(long raceId, RaceStatus status) {
        RaceStatus previous = lastStatus.put(raceId, status);
        ClubAudioSettings settings = clubProfileService.audioSettings();
        switch (status) {
            case GRID -> onGrid(raceId, settings);
            case RUNNING -> {
                if (previous == RaceStatus.STOPPED) {
                    onResume(raceId, settings);
                } else {
                    onStart(raceId, settings);
                }
            }
            case STOPPED -> {
                cancel(raceId);
                if (settings.announceRaceCalls()) {
                    send(raceId, "stop", settings.wording().stop(), null, "raceCalls", null, null);
                }
            }
            case FINISHED -> {
                cancel(raceId);
                // A race abandoned from the grid or before it never ran: nothing to flag
                if (previous != RaceStatus.GRID && previous != RaceStatus.PENDING) {
                    onFinish(raceId, settings);
                }
            }
            default -> cancel(raceId);
        }
    }

    /** The grid call: which race and how many drivers. */
    private void onGrid(long raceId, ClubAudioSettings settings) {
        cancel(raceId);
        PreRaceReadinessDto readiness = raceControlService.preRaceReadiness(raceId);
        gridCalls.put(raceId, readiness.gridCall());
        if (!settings.announceRaceCalls()) {
            return;
        }
        int count = readiness.gridCall().size();
        String drivers = count == 1 ? "1 driver" : count + " drivers";
        send(raceId, "gridCall", Wording.fill(settings.wording().gridCall(), "race", readiness.raceLabel(),
                "drivers", drivers), null, "raceCalls", null, null);
    }

    /**
     * The start: the horn, then "go" (or each driver's call in a stagger start), and the countdown to the end of the
     * race.
     */
    private void onStart(long raceId, ClubAudioSettings settings) {
        cancel(raceId);
        PreRaceReadinessDto readiness = raceControlService.preRaceReadiness(raceId);
        gridCalls.put(raceId, readiness.gridCall());
        String afterHorn = settings.startHorn() ? "start" : null;
        if (settings.startHorn()) {
            send(raceId, "startHorn", null, null, "startHorn", "start", null);
        }
        boolean stagger = "STAGGER".equals(readiness.startType());
        if (!stagger && readiness.startType() != null && settings.announceRaceCalls()) {
            send(raceId, "go", settings.wording().go(), null, "raceCalls", null, afterHorn);
        }
        if (stagger && settings.announceStagger()) {
            long stepMs = Math.max(readiness.staggerIntervalSeconds(), 1) * 1000L;
            List<GridCallSlotDto> slots = readiness.gridCall();
            NameStyle style = settings.tuning().voice().nameStyle("stagger", settings.tuning().firstNamesOnly());
            List<String> everyone = slots.stream().map(AnnouncerCueService::spokenName).toList();
            for (int i = 0; i < slots.size(); i++) {
                GridCallSlotDto slot = slots.get(i);
                String text = SpokenNames.numberedCall(style, slot.carNumber(), spokenName(slot), everyone);
                if (i == 0) {
                    send(raceId, "staggerCall", text, "grid-" + slot.entryId(), "stagger", null, afterHorn);
                } else {
                    later(raceId, Duration.ofMillis(i * stepMs), () ->
                            send(raceId, "staggerCall", text, "grid-" + slot.entryId(), "stagger", null, afterHorn));
                }
            }
        }
        armEndOfRace(raceId, settings);
    }

    /** Resume after a stop: the line, and the countdown worked out again from the clock, which stood still. */
    private void onResume(long raceId, ClubAudioSettings settings) {
        cancel(raceId);
        if (settings.announceRaceCalls()) {
            send(raceId, "resume", settings.wording().resume(), null, "raceCalls", null, null);
        }
        armEndOfRace(raceId, settings);
    }

    /**
     * The calls that count down to the end of a timed race, from the race clock's remaining time: the club's call
     * times, the beeps for its last seconds if on, and at zero the finish horn and "time" ({@link #timeUp}), which
     * also publishes the {@link RaceTimeUpEvent}. Nothing for a race with no length, nothing yet for a rolling start
     * still waiting for its first car ({@link #onClockStarted}), and no event for a clock already at zero. Called
     * only through {@link #armEndOfRace}.
     */
    private void scheduleEndOfRace(long raceId, ClubAudioSettings settings) {
        RaceClockService.RacePlan plan = raceClockService.planOf(raceId).orElse(RaceClockService.RacePlan.NONE);
        if (plan.durationMs() == null) {
            return;
        }
        RaceClockDto raceClock = raceClockService.clockOf(raceId, RaceStatus.RUNNING, plan.durationMs());
        if (!raceClock.running()) {
            // A rolling start waiting for its first car: the clock reads zero, so every timer would fire early. Set
            // again from onClockStarted when the car crosses.
            return;
        }
        long remainingMs = raceClock.remainingMs();
        if (remainingMs > 0) {
            timeUpHornSounded.remove(raceId);
        }
        if (settings.announceCountdown()) {
            for (int secs : settings.countdownIntervals()) {
                long delay = remainingMs - secs * 1000L;
                if (delay > 0) {
                    laterEnd(raceId, Duration.ofMillis(delay), () -> send(raceId, "countdown", countdownText(secs),
                            "countdown-" + secs, "countdown", null, null));
                }
            }
        }
        if (settings.finalBeeps()) {
            for (int left = settings.tuning().finalSeconds(); left >= 1; left--) {
                long delay = remainingMs - left * 1000L;
                if (delay > 0) {
                    String horn = left == 1 ? "tickLast" : "tick";
                    laterEnd(raceId, Duration.ofMillis(delay), () ->
                            send(raceId, "finalBeep", null, null, "tick", horn, null));
                }
            }
        }
        if (remainingMs > 0) {
            // Always set, even with the horn and countdown off, as the end of time is published for other listeners.
            laterEnd(raceId, Duration.ofMillis(remainingMs), () -> timeUp(raceId));
        }
    }

    /**
     * The end of a timed race's time: the horn, once, then "time" spoken after it. The finish does not sound the horn
     * again. Runs on a scheduler thread, so it reads the club's settings as they are now.
     */
    private void timeUp(long raceId) {
        ClubAudioSettings now = clubProfileService.audioSettings();
        synchronized (hornLock) {
            // A finish that got in first has already sounded the horn (and cancelling cannot stop a cue already running)
            if (lastStatus.get(raceId) != RaceStatus.RUNNING) {
                return;
            }
            if (now.finishHorn()) {
                timeUpHornSounded.add(raceId);
                send(raceId, "finishHorn", null, null, "finishHorn", "finish", null);
            }
            if (now.announceCountdown()) {
                send(raceId, "timeUp", now.timeUpText(), null, "countdown", null, now.finishHorn() ? "finish" : null);
            }
        }
        // Outside the lock, so a slow listener cannot hold up a finish; sent whatever the horn and countdown settings
        try {
            eventPublisher.publishEvent(new RaceTimeUpEvent(raceId));
        } catch (RuntimeException e) {
            log.warn("A listener could not take the end of time of race {}", raceId, e);
        }
    }

    /**
     * The finish: the horn (unless it already sounded when the time ran out, which this consumes) and the
     * chequered-flag line, or the abandon line, then the next race a moment later.
     */
    private void onFinish(long raceId, ClubAudioSettings settings) {
        Race race = raceRepository.findById(raceId).orElse(null);
        boolean abandoned = race != null && race.getAbandonedAt() != null;
        if (abandoned) {
            if (settings.announceFinish()) {
                send(raceId, "abandon", settings.wording().abandon(), null, "raceCalls", null, null);
            }
        } else {
            boolean horn;
            synchronized (hornLock) {
                boolean alreadySounded = timeUpHornSounded.remove(raceId);
                horn = settings.finishHorn() && !alreadySounded;
                if (horn) {
                    send(raceId, "finishHorn", null, null, "finishHorn", "finish", null);
                }
            }
            if (settings.announceFinish()) {
                send(raceId, "raceFinished", settings.wording().raceFinished(), "finish", "raceFinished", null,
                        horn ? "finish" : null);
            }
        }
        if (settings.announceNextRace() && !abandoned) {
            later(raceId, NEXT_RACE_DELAY, () -> announceNextRace(raceId));
        }
    }

    /** The next race in the run order and who marshals it (the drivers of the race just finished). */
    private void announceNextRace(long raceId) {
        ClubAudioSettings settings = clubProfileService.audioSettings();
        if (!settings.announceNextRace()) {
            return;
        }
        long eventId = raceControlService.preRaceReadiness(raceId).eventId();
        RunOrderItemDto next = runOrderQuery.findForEvent(eventId).stream()
                .filter(RunOrderItemDto::next).findFirst().orElse(null);
        if (next == null) {
            return;
        }
        PreRaceReadinessDto readiness = raceControlService.preRaceReadiness(next.raceId());
        String text = Wording.fill(settings.wording().nextRace(), "race", readiness.raceLabel());
        if (!readiness.marshalDuty().isEmpty()) {
            NameStyle marshalStyle = settings.tuning().voice().nameStyle("nextRace", false);
            List<String> everyone = readiness.marshalDuty().stream().map(m -> m.driverName()).toList();
            String marshals = String.join(", ", everyone.stream()
                    .map(m -> marshalStyle == NameStyle.FIRST ? SpokenNames.name(marshalStyle, m, everyone) : m)
                    .toList());
            text += " " + Wording.fill(settings.wording().marshals(), "marshals", marshals);
        }
        send(raceId, "nextRace", text, null, "nextRace", null, null);
    }

    /**
     * What is said as a car takes the flag. Whole names use the club's wording as ever; first names put the first
     * name (and a surname initial where two share one) in the wording's place; number only says "Car 3."
     */
    static String carFinishText(ClubAudioSettings settings, NameStyle style, GridCallSlotDto slot,
                                List<String> everyone) {
        if (style == NameStyle.NUMBER || style == NameStyle.NONE) {
            return SpokenNames.numberedCall(NameStyle.NUMBER, slot.carNumber(), spokenName(slot), everyone);
        }
        String name = SpokenNames.name(style, spokenName(slot), everyone);
        String template = settings.wording().carFinish();
        return slot.carNumber() == null && template.contains("{car}")
                ? name + "."
                : Wording.fill(template, "car", slot.carNumber() == null ? "" : slot.carNumber(), "name", name);
    }

    private List<GridCallSlotDto> gridCallsOf(long raceId) {
        return gridCalls.computeIfAbsent(raceId, id -> raceControlService.preRaceReadiness(id).gridCall());
    }

    private static String countdownText(int secsBeforeEnd) {
        int mins = secsBeforeEnd / 60;
        int secs = secsBeforeEnd % 60;
        String label = mins > 0
                ? mins + " minute" + (mins > 1 ? "s" : "") + (secs > 0 ? " " + secs + " seconds" : "")
                : secs + " seconds";
        return label + " remaining.";
    }

    private static String spokenName(GridCallSlotDto slot) {
        return slot.speechName() != null && !slot.speechName().isBlank() ? slot.speechName().strip()
                : slot.driverName();
    }

    private static String firstNameOf(GridCallSlotDto slot) {
        String first = SpeechName.firstName(spokenName(slot));
        return first.isEmpty() ? spokenName(slot) : first;
    }

    /** Sends a cue now. */
    private void send(long raceId, String kind, String text, String clipKey, String route, String horn,
                      String afterHorn) {
        liveTimingHub.broadcastAudioCue(raceId,
                AnnouncerCue.of(clock.millis(), kind, text, clipKey, route, horn, afterHorn));
    }

    /** Runs {@code work} after {@code delay} unless the race stops or finishes first. */
    private void later(long raceId, Duration delay, Runnable work) {
        later(pending, raceId, delay, work);
    }

    /** As {@link #later(long, Duration, Runnable)}, for the end-of-time timers. */
    private void laterEnd(long raceId, Duration delay, Runnable work) {
        later(endTimers, raceId, delay, work);
    }

    private void later(Map<Long, List<ScheduledFuture<?>>> into, long raceId, Duration delay, Runnable work) {
        ScheduledFuture<?> future = scheduler.schedule(() -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                log.warn("Could not send a timed announcement for race {}", raceId, e);
            }
        }, clock.instant().plus(delay));
        if (future != null) {
            into.computeIfAbsent(raceId, id -> new CopyOnWriteArrayList<>()).add(future);
        }
    }

    /** Drops the race's waiting cues, end-of-time timers included. */
    private void cancel(long raceId) {
        synchronized (timerLock) {
            dropEndTimers(raceId);
        }
        List<ScheduledFuture<?>> waiting = pending.remove(raceId);
        if (waiting != null) {
            new ArrayList<>(waiting).forEach(f -> f.cancel(false));
        }
    }

    private void dropEndTimers(long raceId) {
        List<ScheduledFuture<?>> waiting = endTimers.remove(raceId);
        if (waiting != null) {
            new ArrayList<>(waiting).forEach(f -> f.cancel(false));
        }
    }
}
