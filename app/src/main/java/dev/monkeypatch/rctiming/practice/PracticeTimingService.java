package dev.monkeypatch.rctiming.practice;

import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.practice.PracticeDriver;
import dev.monkeypatch.rctiming.domain.practice.PracticeDriverRepository;
import dev.monkeypatch.rctiming.domain.practice.PracticeLap;
import dev.monkeypatch.rctiming.domain.practice.PracticeLapRepository;
import dev.monkeypatch.rctiming.domain.practice.PracticeSession;
import dev.monkeypatch.rctiming.domain.practice.PracticeSessionRepository;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.practice.dto.PracticeTimingRowDto;
import dev.monkeypatch.rctiming.query.competitor.TransponderOwnerDto;
import dev.monkeypatch.rctiming.query.competitor.TransponderOwnerQuery;
import dev.monkeypatch.rctiming.timing.LapPassingEvent;
import dev.monkeypatch.rctiming.timing.dto.IgnoredLapDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Practice session lap processing service.
 *
 * Unlike race timing, each practice lap is saved as it happens: the live table is built in memory
 * ({@link LivePracticeState}) and the lap row is written in the same transaction.
 *
 * Listens to the same LapPassingEvent as LapTimingService, but only acts when a practice session is
 * RUNNING. Practice is meant for the time between races: LapTimingService ignores a passing with no running
 * race ({@link LapPassingEvent#NO_RACE}), so then only practice counts it. A running race stops practice
 * and blocks it starting (PRACTICE-03), and a passing made during a race is ignored here as well, so a
 * practice session left running by a restart can't count the race's laps.
 *
 * Runs on the single timing thread, like LapTimingService, so passings arrive in decoder order. Lap time
 * is the difference between a transponder's consecutive rtcTimeMicros (UTC epoch microseconds, as in
 * LiveRaceState). CrossingTime uses the injected clock (the time the server handled the passing).
 */
@Service
public class PracticeTimingService {

    private static final Logger log = LoggerFactory.getLogger(PracticeTimingService.class);

    private final PracticeSessionRepository sessionRepository;
    private final PracticeLapRepository lapRepository;
    private final PracticeDriverRepository driverRepository;
    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;
    private final UserRepository userRepository;
    private final PracticeTimingHub timingHub;
    private final TransponderOwnerQuery ownerQuery;
    private final ExperimentalSettingsService experiments;
    private final ClubProfileService clubProfileService;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    /** The experimental switch for matching cars against history and the entry list (#1177). */
    static final String MATCH_SWITCH = "practiceMatch";
    private static final DateTimeFormatter MATCH_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);

    /** Active practice session states keyed by sessionId. */
    private final Map<Long, LivePracticeState> activeStates = new ConcurrentHashMap<>();

    @Autowired
    public PracticeTimingService(PracticeSessionRepository sessionRepository,
                                 PracticeLapRepository lapRepository,
                                 PracticeDriverRepository driverRepository,
                                 EntryRepository entryRepository,
                                 CompetitorRepository competitorRepository,
                                 UserRepository userRepository,
                                 PracticeTimingHub timingHub,
                                 TransponderOwnerQuery ownerQuery,
                                 ExperimentalSettingsService experiments,
                                 ClubProfileService clubProfileService,
                                 ApplicationEventPublisher publisher) {
        this(sessionRepository, lapRepository, driverRepository, entryRepository, competitorRepository,
                userRepository, timingHub, ownerQuery, experiments, clubProfileService, publisher, Clock.systemUTC());
    }

    PracticeTimingService(PracticeSessionRepository sessionRepository,
                          PracticeLapRepository lapRepository,
                          PracticeDriverRepository driverRepository,
                          EntryRepository entryRepository,
                          CompetitorRepository competitorRepository,
                          UserRepository userRepository,
                          PracticeTimingHub timingHub,
                          TransponderOwnerQuery ownerQuery,
                          ExperimentalSettingsService experiments,
                          ClubProfileService clubProfileService,
                          ApplicationEventPublisher publisher,
                          Clock clock) {
        this.clubProfileService = clubProfileService;
        this.publisher = publisher;
        this.clock = clock;
        this.ownerQuery = ownerQuery;
        this.experiments = experiments;
        this.sessionRepository = sessionRepository;
        this.lapRepository = lapRepository;
        this.driverRepository = driverRepository;
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.userRepository = userRepository;
        this.timingHub = timingHub;
    }

    /**
     * Begin tracking a newly started practice session.
     * Called from PracticeSessionService.start() after the session is persisted.
     */
    public void startSession(PracticeSession session) {
        LivePracticeState state = new LivePracticeState(session.getBestLapN(), session.getPauseSeconds());
        activeStates.put(session.getId(), state);
        log.info("Practice session {} ({}) started timing", session.getId(), session.getName());
    }

    /**
     * Stop tracking a practice session.
     * Called from PracticeSessionService.stop() after the session is persisted.
     */
    public void stopSession(Long sessionId) {
        activeStates.remove(sessionId);
        log.info("Practice session {} stopped timing", sessionId);
    }

    /**
     * Handle LapPassingEvent. Processes only when a practice session is RUNNING and no race is: a passing
     * with a race id belongs to the race and LapTimingService.
     *
     * <p>Runs on the timing thread, in its own write transaction per passing. The lap row is saved and the table
     * broadcast inside it. A failure rolls that passing's lap back and, being an event listener, reaches
     * {@code DecoderListener}, which logs it and carries on.
     */
    @EventListener
    @Transactional
    public void onLapPassing(LapPassingEvent event) {
        if (event.raceId() != LapPassingEvent.NO_RACE) {
            return;
        }
        // Check for a running practice session
        PracticeSession session = sessionRepository.findRunningSession().orElse(null);
        if (session == null) {
            return;
        }

        LivePracticeState state = activeStates.get(session.getId());
        if (state == null) {
            // Race condition: session found as RUNNING in DB but not yet tracked locally
            // (e.g. server restart). Re-initialise gracefully.
            startSession(session);
            state = activeStates.get(session.getId());
        }

        String transponderNumber = event.transponderNumber();
        Instant crossingTime = clock.instant();

        long minimumMs = clubProfileService.liveTimingSettings().minLapMs();
        LivePracticeState.Passing passing = state.notePassing(transponderNumber, event.rtcTimeMicros(),
                () -> lapRepository.highestRunNumber(session.getId(), transponderNumber),
                minimumMs);
        if (passing.ignoredAfterMs() != null) {
            reportIgnored(session, state, transponderNumber, passing.ignoredAfterMs(), minimumMs);
            return;
        }
        Long lapTimeMs = passing.lapTimeMs();

        // Resolve transponder → competitor: named in this session first, then through the session's event entries
        // (L10, #18). A transponder neither names stays unknown.
        String racerName = state.knownName(transponderNumber);
        if (racerName == null) {
            racerName = resolveCompetitorName(session, transponderNumber);
        }

        // Record in in-memory state
        state.recordLap(transponderNumber, null, racerName, lapTimeMs, passing.runNumber());
        matchOnce(session, state, transponderNumber);

        // Persist lap record (only when we have a real lap time)
        if (lapTimeMs != null) {
            // Asks the database once per transponder, for laps saved before a restart; after that it counts.
            // The highest saved number, not the row count: the numbers need not be unbroken
            int lapNumber = state.nextLapNumber(transponderNumber, () -> lapRepository
                    .findByPracticeSessionIdAndTransponderNumberOrderByLapNumberAsc(
                            session.getId(), transponderNumber).stream()
                    .map(PracticeLap::getLapNumber)
                    .filter(java.util.Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .max()
                    .orElse(0));

            PracticeLap lap = new PracticeLap();
            lap.setPracticeSessionId(session.getId());
            lap.setTransponderNumber(transponderNumber);
            lap.setLapNumber(lapNumber);
            lap.setRunNumber(passing.runNumber());
            lap.setLapTimeMs(lapTimeMs);
            lap.setCrossingTime(crossingTime);
            lapRepository.save(lap);
        }

        // Broadcast positions
        List<PracticeTimingRowDto> rows = state.calculatePositions();
        timingHub.broadcastTimingUpdate(session.getId(), rows);

        // Broadcast unknown transponders if any
        Set<String> unknown = state.getUnknownTransponders();
        if (!unknown.isEmpty()) {
            timingHub.broadcastUnknownTransponders(session.getId(), unknown);
        }
    }

    /** Flashes an ignored crossing to officials and publishes it for the audit log (#1193). Timing thread. */
    private void reportIgnored(PracticeSession session, LivePracticeState state, String transponderNumber,
                               long sinceMs, long minimumMs) {
        String name = state.knownName(transponderNumber);
        timingHub.broadcastIgnoredLap(session.getId(), new IgnoredLapDto(transponderNumber, name, null, sinceMs,
                minimumMs, clock.millis()));
        try {
            publisher.publishEvent(new PracticeLapIgnoredEvent(session.getId(), session.getEventId(),
                    transponderNumber, name, sinceMs, minimumMs));
        } catch (TaskRejectedException e) {
            log.warn("Could not audit an ignored lap in practice session {}", session.getId(), e);
        }
    }

    /**
     * Get current timing snapshot. Called from a request thread when a screen loads, before the live broadcasts
     * take over.
     * Returns in-memory state if session is active, else rebuilds from DB (for stopped sessions).
     */
    public List<PracticeTimingRowDto> getSnapshot(Long sessionId) {
        LivePracticeState state = activeStates.get(sessionId);
        if (state != null) {
            return state.calculatePositions();
        }
        // Session not active — build from persisted laps
        return buildSnapshotFromDb(sessionId);
    }

    /**
     * Shows a name against a transponder in a running session, after {@link PracticeDriverService} has saved it.
     * Laps already counted take the name too; a stopped session reads it from the saved match.
     */
    public void nameTransponder(Long sessionId, String transponderNumber, String racerName) {
        LivePracticeState state = activeStates.get(sessionId);
        if (state != null) {
            state.linkTransponder(transponderNumber, null, racerName);
            // A name given by an official replaces what the match found; the car is still off the entry list or not
            boolean notEntered = sessionRepository.findById(sessionId)
                    .map(s -> isNotEntered(s, transponderNumber)).orElse(false);
            state.annotate(transponderNumber, null, 0, notEntered);
            timingHub.broadcastTimingUpdate(sessionId, state.calculatePositions());
        }
    }

    /**
     * The drivers whose transponder lists hold the number, newest first, to suggest in the name dialog (#1177).
     * Empty while the match experiment is off. Read only.
     */
    public List<TransponderOwnerDto> ownersOf(String transponderNumber) {
        return experiments.isOn(MATCH_SWITCH) ? ownerQuery.ownersOf(transponderNumber) : List.of();
    }

    /**
     * Matches a car against history and the event's entry list, the first time it is seen after a session start or an
     * event change (#1177). With the experiment off it does nothing (and a car seen while it is off is not matched
     * until the next event change or session start, so the switch is read once per car, not per passing). A car with no name that exactly one driver's
     * transponder list holds is named after them, with a note saying when they last had it; several drivers leave
     * it unknown with a count, to choose from. In a session tied to an event, a car whose number is on no active
     * entry of the event is marked not entered, and is still timed. Runs on the timing thread for a new car, so
     * it makes one indexed read of the lists and one of the event's entries, once per car and not per passing.
     */
    private void matchOnce(PracticeSession session, LivePracticeState state, String transponderNumber) {
        if (!state.firstMatch(transponderNumber) || !experiments.isOn(MATCH_SWITCH)) {
            return;
        }
        String matchNote = null;
        int suggestions = 0;
        if (state.knownName(transponderNumber) == null) {
            List<TransponderOwnerDto> owners = ownerQuery.ownersOf(transponderNumber);
            if (owners.size() == 1) {
                TransponderOwnerDto owner = owners.get(0);
                state.linkTransponder(transponderNumber, null, owner.displayName());
                matchNote = "Matched: last had it " + MATCH_DATE.format(owner.lastSeenAt().atZone(ZoneOffset.UTC));
            } else {
                suggestions = owners.size();
            }
        }
        state.annotate(transponderNumber, matchNote, suggestions, isNotEntered(session, transponderNumber));
    }

    /** True when the session is tied to an event and no active entry of it holds the number. */
    private boolean isNotEntered(PracticeSession session, String transponderNumber) {
        return session.getEventId() != null && entryRepository.findByEventId(session.getEventId())
                .stream().noneMatch(e -> e.getStatus() != EntryStatus.WITHDRAWN && e.hasTransponder(transponderNumber));
    }

    /**
     * After a running session's event was chosen or changed, names the cars the table still shows as unknown that an
     * entry of the new event uses, and broadcasts the table and the shorter unknown list. A car already named, by an
     * official or by the previous event's entries, keeps that name until the session stops and is read again. Does nothing when the session is not being timed. Called from
     * {@link PracticeSessionService#setEvent} after the commit, on the request thread.
     */
    public void refreshNames(PracticeSession session) {
        LivePracticeState state = activeStates.get(session.getId());
        if (state == null) {
            return;
        }
        for (String transponder : state.getUnknownTransponders()) {
            String name = resolveCompetitorName(session, transponder);
            if (name != null) {
                state.linkTransponder(transponder, null, name);
            }
        }
        // The event changed, so every car's entered state is worked out again
        state.forgetMatches();
        state.getAllTransponders().forEach(t -> matchOnce(session, state, t));
        timingHub.broadcastTimingUpdate(session.getId(), state.calculatePositions());
        timingHub.broadcastUnknownTransponders(session.getId(), state.getUnknownTransponders());
    }

    private List<PracticeTimingRowDto> buildSnapshotFromDb(Long sessionId) {
        PracticeSession session = sessionRepository.findById(sessionId).orElse(null);
        if (session == null) {
            return Collections.emptyList();
        }

        LivePracticeState state = new LivePracticeState(session.getBestLapN(), session.getPauseSeconds());
        List<PracticeLap> laps = lapRepository.findByPracticeSessionIdOrderByCrossingTimeAsc(sessionId);

        // Laps recorded before L10 carry a user; later ones are named through the event's entries
        Map<String, Optional<String>> competitorNames = new HashMap<>();
        Map<Long, Optional<String>> userNames = new HashMap<>();
        for (PracticeLap lap : laps) {
            Long userId = lap.getUserId();
            String racerName = userId != null
                    ? userNames.computeIfAbsent(userId, id -> userRepository.findById(id)
                            .map(u -> u.getFirstName() + " " + u.getLastName())).orElse(null)
                    : competitorNames.computeIfAbsent(lap.getTransponderNumber(),
                            t -> Optional.ofNullable(resolveCompetitorName(session, t))).orElse(null);
            state.recordLap(
                    lap.getTransponderNumber(),
                    userId,
                    racerName,
                    lap.getLapTimeMs(),
                    lap.getRunNumber() == null ? 1 : lap.getRunNumber()
            );
        }
        state.getAllTransponders().forEach(t -> matchOnce(session, state, t));

        return state.calculatePositions();
    }

    /**
     * The competitor this transponder was named as in the session, else the one whose active entry in the session's
     * event uses it, if any.
     */
    private String resolveCompetitorName(PracticeSession session, String transponderNumber) {
        Optional<String> named = driverRepository
                .findByPracticeSessionIdAndTransponderNumber(session.getId(), transponderNumber)
                .map(PracticeDriver::getCompetitorId)
                .flatMap(competitorRepository::findById)
                .map(Competitor::getDisplayName);
        if (named.isPresent()) {
            return named.get();
        }
        if (session.getEventId() == null) {
            return null;
        }
        return entryRepository.findByEventId(session.getEventId()).stream()
                .filter(e -> e.getStatus() != EntryStatus.WITHDRAWN)
                .filter(e -> e.hasTransponder(transponderNumber))
                .map(Entry::getCompetitorId)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .flatMap(competitorRepository::findById)
                .map(Competitor::getDisplayName)
                .orElse(null);
    }
}
