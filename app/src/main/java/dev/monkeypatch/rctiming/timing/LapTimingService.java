package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.racecontrol.MarshalService;
import dev.monkeypatch.rctiming.domain.racecontrol.RefereeService;
import dev.monkeypatch.rctiming.domain.racecontrol.TransponderLinkService;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.club.LiveTimingSettings;
import dev.monkeypatch.rctiming.domain.club.LiveTimingSettingsChangedEvent;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.competitor.NameVisibilityChangedEvent;
import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.query.racecontrol.LapThresholdQuery;
import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;
import dev.monkeypatch.rctiming.timing.battle.BattleTracker;
import dev.monkeypatch.rctiming.timing.dto.IgnoredLapDto;
import dev.monkeypatch.rctiming.timing.dto.JumpStartDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import dev.monkeypatch.rctiming.timing.dto.MarshalAdjustmentDto;
import dev.monkeypatch.rctiming.timing.dto.WrongHeatDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory race state manager for live timing.
 * Holds a {@code ConcurrentHashMap<Long, LiveRaceState>} keyed by raceId.
 * Positions are calculated in memory and broadcast over STOMP — never persisted during a race.
 *
 * <p><strong>Threading.</strong> Decoder passings reach {@link #onLapPassing} synchronously on the
 * single timing thread ({@code timingExecutor}), so they are handled one at a time in decoder order and
 * broadcasts go out in that order. REST requests (marshal laps, lap penalties, transponder links) call in from
 * request threads; {@link LiveRaceState}'s own methods are synchronized, which is what keeps those changes
 * apart from the timing thread's.
 *
 * <p>Each change is made under that lock, but the positions it broadcasts are worked out in a second,
 * separate call. A passing landing between the two is in both snapshots, so a request thread's broadcast can
 * carry a later picture than the timing thread's that follows it. Clients take the latest message as the
 * truth, and the stored result comes from the state itself, not from a broadcast, so this is harmless.
 */
@Service
@EnableConfigurationProperties(TimingProperties.class)
public class LapTimingService {

    private static final Logger log = LoggerFactory.getLogger(LapTimingService.class);

    private final Map<Long, LiveRaceState> states = new ConcurrentHashMap<>();
    /**
     * How early a car may cross before its turn without being called a jump start: clock and decoder times differ.
     * The clock is read when the passing is handled, so a backlog on the timing thread can only hide a marginal
     * jump start, never invent one.
     */
    static final long JUMP_START_GRACE_MS = 250;
    /**
     * Races whose state was released and that have not started again. A passing whose race lookup ran before the
     * finish or restart committed can reach {@link #onLapPassing} after the release; without this it would
     * recreate the state and the next start would carry one stale lap.
     */
    private final Set<Long> released = ConcurrentHashMap.newKeySet();
    private final LiveTimingHub liveTimingHub;
    private final RaceEntryRepository raceEntryRepository;
    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;
    private final LapThresholdQuery lapThresholdQuery;
    private final RaceClockService raceClockService;
    private final ApplicationEventPublisher publisher;
    /** Where the club's battle gap is read from; null in tests that do not need it. */
    private final ClubProfileService clubProfileService;
    /** How long a car may stand still before it is judged stopped; set by Spring, the default in tests. */
    private int stalledAfterLaps = LiveRaceState.DEFAULT_STALLED_AFTER_LAPS;
    /** Each running race's length and stagger, read once so a passing never queries for them. */
    private final Map<Long, RaceClockService.RacePlan> plans = new ConcurrentHashMap<>();
    /** The entries already seen finished, for each race, so each car is called once. */
    private final Map<Long, Set<Long>> finishedSeen = new ConcurrentHashMap<>();
    /** One lock for each race's table sends. */
    private final Map<Long, Object> sendLocks = new ConcurrentHashMap<>();

    /** Without a club profile service the battle gap stays at its default. */
    public LapTimingService(LiveTimingHub liveTimingHub,
                            RaceEntryRepository raceEntryRepository,
                            EntryRepository entryRepository,
                            CompetitorRepository competitorRepository,
                            LapThresholdQuery lapThresholdQuery,
                            RaceClockService raceClockService,
                            ApplicationEventPublisher publisher) {
        this(liveTimingHub, raceEntryRepository, entryRepository, competitorRepository, lapThresholdQuery,
                raceClockService, publisher, null);
    }

    @Autowired
    public LapTimingService(LiveTimingHub liveTimingHub,
                            RaceEntryRepository raceEntryRepository,
                            EntryRepository entryRepository,
                            CompetitorRepository competitorRepository,
                            LapThresholdQuery lapThresholdQuery,
                            RaceClockService raceClockService,
                            ApplicationEventPublisher publisher,
                            ClubProfileService clubProfileService) {
        this(liveTimingHub, raceEntryRepository, entryRepository, competitorRepository, lapThresholdQuery,
                raceClockService, publisher, clubProfileService, Clock.systemUTC());
    }

    /** As above with the clock the derived values read "now" from; a fixed clock in tests. */
    LapTimingService(LiveTimingHub liveTimingHub,
                     RaceEntryRepository raceEntryRepository,
                     EntryRepository entryRepository,
                     CompetitorRepository competitorRepository,
                     LapThresholdQuery lapThresholdQuery,
                     RaceClockService raceClockService,
                     ApplicationEventPublisher publisher,
                     ClubProfileService clubProfileService,
                     Clock clock) {
        this.clock = clock;
        this.clubProfileService = clubProfileService;
        this.liveTimingHub = liveTimingHub;
        this.raceEntryRepository = raceEntryRepository;
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.lapThresholdQuery = lapThresholdQuery;
        this.raceClockService = raceClockService;
        this.publisher = publisher;
    }

    /** Where "now" comes from for the derived values. */
    private final Clock clock;
    /**
     * What was last sent for each race, with its elapsed times removed so the tick sends only when a value flipped,
     * and when the race clock last started running so a stop or a resume is sent too.
     */
    private final Map<Long, LastSent> lastSentDerived = new ConcurrentHashMap<>();

    /** One race's last-sent table for flip detection: {@code runningSince} is null while the race clock is not running. */
    private record LastSent(Long runningSince, List<LiveTimingRowDto> bare) {}

    /** Tells a wrong-heat driver from an unknown transponder; null in tests that do not need it. */
    private WrongHeatFinder wrongHeatFinder;

    @Autowired(required = false)
    void setWrongHeatFinder(WrongHeatFinder wrongHeatFinder) {
        this.wrongHeatFinder = wrongHeatFinder;
    }

    /** Applies {@code rctiming.timing.stalled-after-laps} from the next race state made. */
    @Autowired(required = false)
    void setTimingProperties(TimingProperties properties) {
        this.stalledAfterLaps = properties.stalledAfterLaps();
    }

    /**
     * Returns existing LiveRaceState for this raceId, or creates a new one and pre-loads
     * entry display names so calculatePositions() can include driver names, and each entry's
     * minimum lap time. A change to a track or class minimum mid-race is picked up only when the race resumes, a driver is added
     * or the club's live timing settings are saved.
     */
    public LiveRaceState stateFor(long raceId) {
        return states.computeIfAbsent(raceId, id -> {
            LiveRaceState state = new LiveRaceState(battleSettings());
            state.setSharedPlacesOnTies(sharedPlacesOnTies());
            state.setStalledAfterLaps(stalledAfterLaps);
            state.setManualDuplicateWindowMs(manualDuplicateWindowMs());
            loadEntryNames(id, state);
            state.putMinLaps(lapThresholdQuery.minimumLapsForRace(id));
            state.putStartOffsets(startOffsets(id));
            putStaggerRules(state, id);
            raceClockService.startOf(id).ifPresent(start -> state.putRaceStart(start.startedAtMs(), start.rolling()));
            return state;
        });
    }

    /**
     * The entry a transponder number belongs to in a race (#676): a runtime link first, then the entries' own numbers,
     * as {@link #onLapPassing} does. Empty when unknown or when more than one entry matches. Runs on the timing thread
     * for sector times; it queries the database like a passing does.
     */
    public Optional<Long> entryOf(long raceId, String transponderNumber) {
        Long linked = peek(raceId).map(state -> state.getRuntimeLink(transponderNumber)).orElse(null);
        return Optional.ofNullable(linked != null ? linked : resolveEntryId(raceId, transponderNumber));
    }

    /**
     * Whether the club cuts times to hundredths, where cars with equal laps and time share a place. Read as a race's
     * state is made and again when a result is stored with corrections, so both use the same rule.
     */
    public boolean sharedPlacesOnTies() {
        return clubProfileService != null && clubProfileService.liveTimingSettings().truncateToHundredths();
    }

    /** The club's duplicate window for hand taps (#956), read once as a race's state is made. */
    private long manualDuplicateWindowMs() {
        return clubProfileService == null ? LiveTimingSettings.defaults().manualDuplicateWindowMs()
                : clubProfileService.liveTimingSettings().manualDuplicateWindowMs();
    }

    /** The club's battle thresholds, read once as a race's state is made so a passing never queries for them. */
    private BattleTracker.Settings battleSettings() {
        return clubProfileService == null ? BattleTracker.Settings.defaults()
                : battleSettings(clubProfileService.liveTimingSettings());
    }

    private static BattleTracker.Settings battleSettings(LiveTimingSettings s) {
        return new BattleTracker.Settings(s.battleGapMs(), s.battleTrendMsPerLap(), s.battleFastMsPerLap(),
                s.battleHoldLaps());
    }

    /** The club changed its live timing thresholds (#505): races in progress take them from their next update. */
    @EventListener
    public void onLiveTimingSettingsChanged(LiveTimingSettingsChangedEvent event) {
        BattleTracker.Settings settings = battleSettings(event.settings());
        states.forEach((raceId, state) -> {
            // So a minimum set too high can be lowered while the race runs (#1193)
            state.putMinLaps(lapThresholdQuery.minimumLapsForRace(raceId));
            state.setBattleSettings(settings);
            state.setSharedPlacesOnTies(event.settings().truncateToHundredths());
            state.setManualDuplicateWindowMs(event.settings().manualDuplicateWindowMs());
        });
    }

    /** A competitor's public name changed (#265): races in progress take the new names from the next row. */
    @EventListener
    public void onNameVisibilityChanged(NameVisibilityChangedEvent event) {
        states.forEach(this::loadEntryNames);
    }

    /**
     * Sends the order to the boards and, from the same rows, the battles it shows (#505), the battles only when they
     * changed since the last update. Every change to the order goes through here, so the two topics agree. Runs on
     * the timing thread or a request thread.
     */
    private void broadcastTiming(long raceId, LiveRaceState state) {
        LiveRaceState.TimingSnapshot snapshot = state.snapshot();
        sendRows(raceId, snapshot.rows());
        if (snapshot.battlesChanged()) {
            liveTimingHub.broadcastBattles(raceId, snapshot.battles());
        }
        if (publisher != null) {
            publisher.publishEvent(new BattlesAdvancedEvent(raceId, snapshot.battles(),
                    snapshot.rows().stream().anyMatch(row -> row.lapsCompleted() >= 1),
                    raceClockService.runningSinceMs(raceId).isPresent()));
        }
    }

    /**
     * Sends the rows with their derived values (#966) and remembers them so {@link #refreshDerived} can tell later
     * whether anything but time moved. Runs on the timing thread or a request thread.
     */
    private void sendRows(long raceId, List<LiveTimingRowDto> rows) {
        // One race's tables go out one at a time, so an older table cannot overtake a newer one
        synchronized (sendLock(raceId)) {
            List<LiveTimingRowDto> decorated = derive(raceId, rows);
            lastSentDerived.put(raceId, lastSentOf(raceId, decorated));
            liveTimingHub.broadcastTimingUpdate(raceId, decorated);
            announceFinishers(raceId, decorated);
            if (publisher != null) {
                publisher.publishEvent(new TimingRowsSentEvent(raceId, decorated));
            }
        }
    }

    /**
     * Publishes a {@link CarFinishedEvent} for each car whose row is finished for the first time (#968). The first
     * table of a race only records who is already home, so a race picked up part-way after a restart does not call
     * its finished cars again. Called with the race's send lock held.
     */
    private void announceFinishers(long raceId, List<LiveTimingRowDto> rows) {
        boolean first = !finishedSeen.containsKey(raceId);
        Set<Long> seen = finishedSeen.computeIfAbsent(raceId, id -> ConcurrentHashMap.newKeySet());
        for (LiveTimingRowDto row : rows) {
            if (row.finished() && seen.add(row.entryId()) && !first && publisher != null) {
                publisher.publishEvent(new CarFinishedEvent(raceId, row.entryId()));
            }
        }
    }

    private Object sendLock(long raceId) {
        return sendLocks.computeIfAbsent(raceId, id -> new Object());
    }

    private LastSent lastSentOf(long raceId, List<LiveTimingRowDto> decorated) {
        return new LastSent(raceClockService.runningSinceMs(raceId).orElse(null), withoutElapsed(decorated));
    }

    /** The race's current order with derived values, as sent to the boards; empty for a race with no live timing. */
    public List<LiveTimingRowDto> derivedPositions(long raceId) {
        return peek(raceId).map(state -> derive(raceId, state.calculatePositions())).orElse(List.of());
    }

    /**
     * Once a second for each race with live state (called by {@link LiveTimingTicker}, on the scheduler thread):
     * works the derived values out again and sends the table only if a value other than a lap's elapsed time
     * changed, such as a car going late or losing signal, so the boards need no clock of their own.
     */
    void refreshDerived() {
        for (Map.Entry<Long, LiveRaceState> e : states.entrySet()) {
            long raceId = e.getKey();
            try {
                refreshDerived(raceId, e.getValue());
            } catch (RuntimeException ex) {
                // One race's failure must not stop the others
                log.warn("Could not refresh the live timing values of race {}", raceId, ex);
            }
        }
    }

    /**
     * One race of {@link #refreshDerived()}. A stop or a resume changes {@code runningSince}, which counts as a flip,
     * so the boards drop or restart their lap bars.
     */
    private void refreshDerived(long raceId, LiveRaceState state) {
        synchronized (sendLock(raceId)) {
            if (released.contains(raceId) || states.get(raceId) != state) {
                return;
            }
            List<LiveTimingRowDto> decorated = derive(raceId, state.calculatePositions());
            LastSent now = lastSentOf(raceId, decorated);
            if (!now.equals(lastSentDerived.put(raceId, now))) {
                liveTimingHub.broadcastTimingUpdate(raceId, decorated);
            }
        }
    }

    private static List<LiveTimingRowDto> withoutElapsed(List<LiveTimingRowDto> rows) {
        return rows.stream().map(r -> r.withDerived(r.derived() == null ? null : r.derived().withoutElapsed(),
                r.lapsDown(), r.intervalLapsDown())).toList();
    }

    private List<LiveTimingRowDto> derive(long raceId, List<LiveTimingRowDto> rows) {
        RaceClockService.RacePlan plan = planOf(raceId);
        Long runningSince = raceClockService.runningSinceMs(raceId).orElse(null);
        Long remaining = null;
        if (runningSince != null && plan.durationMs() != null) {
            remaining = raceClockService.clockOf(raceId, RaceStatus.RUNNING, plan.durationMs()).remainingMs();
        }
        LiveTimingSettings settings = clubProfileService == null ? LiveTimingSettings.defaults()
                : clubProfileService.liveTimingSettings();
        Map<Long, Long> windowEnds = peek(raceId).map(state -> state.windowEndsMs(plan.durationMs()))
                .orElse(Map.of());
        return LiveTimingDerived.apply(rows, new LiveTimingDerived.Context(clock.millis(), runningSince, remaining,
                settings.lateMarginMs(), settings.closeGapMs(), windowEnds));
    }

    /** The race's battles as of the last update; empty for a race with no live timing. */
    public List<BattleGroupDto> battlesOf(long raceId) {
        return peek(raceId).map(LiveRaceState::battles).orElse(List.of());
    }

    /**
     * A car was marked as not started, or the mark was taken back: the end of a race in progress stops waiting for it,
     * or waits again. Does nothing when the race has no live state yet, which reads the mark as it is made. Called
     * on a request thread; the state is synchronised.
     */
    public void setNotRacing(long raceId, long entryId, boolean out) {
        peek(raceId).ifPresent(state -> state.setNotRacing(entryId, out));
    }

    /**
     * Read-only access — returns the state if present, empty if race has had no lap events yet.
     */
    public Optional<LiveRaceState> peek(long raceId) {
        return Optional.ofNullable(states.get(raceId));
    }

    /**
     * Handles a LapPassingEvent published by the ApplicationEventPublisher.
     * Resolves transponder number → entry ID, first checking runtime links (from retroactive
     * linking), then falling back to the entries' primary and secondary numbers in the DB.
     *
     * <p>A passing with no running race ({@link LapPassingEvent#NO_RACE}) is for practice only and is
     * ignored here; otherwise it would create state for a race that does not exist. A passing that resolves to an
     * entry also starts the race clock of a rolling start that is waiting for its first car
     * ({@link RaceClockService#onFirstPassing}).
     */
    @EventListener(LapPassingEvent.class)
    public void onLapPassing(LapPassingEvent event) {
        long raceId = event.raceId();
        if (raceId == LapPassingEvent.NO_RACE) {
            return;
        }
        if (released.contains(raceId)) {
            log.debug("Dropped a passing for race {}, which has been released", raceId);
            return;
        }
        String transponderNumber = event.transponderNumber();

        LiveRaceState state = stateFor(raceId);
        if (released.contains(raceId)) {
            // Released between the check above and stateFor, which then made a new state: take it away again
            states.remove(raceId);
            return;
        }

        if (!state.hasRaceStart()) {
            // The state was made before the race started (a link or marshal call on the grid): take the start now
            raceClockService.startOf(raceId).ifPresent(start -> state.putRaceStart(start.startedAtMs(), start.rolling()));
        }

        // Check runtime links first — these take priority over transponderNumberSnapshot
        Long entryId = state.getRuntimeLink(transponderNumber);
        if (entryId == null) {
            entryId = resolveEntryId(raceId, transponderNumber);
        }

        boolean early = false;
        if (entryId != null) {
            // A rolling start's clock waits for the first car; this starts it
            raceClockService.onFirstPassing(raceId);
            // Read once, so the jump start check, the start and the lap crediting judge the passing at one instant
            RaceClockService.RacePlan stagger = planOf(raceId);
            if (stagger.staggerIntervalMs() > 0) {
                long elapsedMs = raceClockService.clockOf(raceId, RaceStatus.RUNNING, stagger.durationMs())
                        .elapsedMs();
                checkJumpStart(raceId, state, entryId, elapsedMs);
                early = crossedBeforeSlot(state, entryId, elapsedMs);
                settleStaggerStart(raceId, state, entryId, elapsedMs);
            }
        }

        long seenAtMs = System.currentTimeMillis();
        boolean firstUnknown = false;
        if (early) {
            // A jump start is flagged but not counted: the car's first lap starts at its next crossing, after its slot
            state.recordIgnoredPassing(event, System.currentTimeMillis());
        } else {
            firstUnknown = state.applyLapPassing(event, entryId, System.currentTimeMillis(),
                    windowEnded(raceId, state, entryId));
            state.takeShortLap().ifPresent(lap -> reportShortLap(raceId, state, transponderNumber, lap));
        }

        if (entryId == null && firstUnknown) {
            Optional<WrongHeatDto> wrongHeat = findWrongHeat(raceId, transponderNumber);
            if (wrongHeat.isPresent() && state.recordWrongHeat(wrongHeat.get())) {
                log.warn("Race {}: transponder {} belongs to entry {}, who is not in this race; passings held back",
                        raceId, transponderNumber, wrongHeat.get().entryId());
                liveTimingHub.broadcastWrongHeat(raceId, state.wrongHeats());
            } else {
                liveTimingHub.broadcastUnknownTransponder(raceId, transponderNumber,
                        state.countPassingsForTransponder(transponderNumber), seenAtMs);
            }
        } else if (entryId == null && state.wrongHeatOf(transponderNumber).isEmpty()) {
            // A later crossing of a number already raised: the screen flashes its box (#1035)
            liveTimingHub.broadcastUnknownTransponder(raceId, transponderNumber,
                    state.countPassingsForTransponder(transponderNumber), seenAtMs);
        }

        broadcastTiming(raceId, state);

        if (allWindowsEnded(raceId, state) && state.takeFinishRequest()) {
            publisher.publishEvent(new AllCarsFlaggedEvent(raceId));
        }
    }

    /** Flashes an ignored crossing to officials and publishes it for the audit log (#1193). Timing thread. */
    private void reportShortLap(long raceId, LiveRaceState state, String transponderNumber,
                                LiveRaceState.ShortLap lap) {
        liveTimingHub.broadcastIgnoredLap(raceId, new IgnoredLapDto(transponderNumber, state.entryName(lap.entryId()),
                state.entryCarNumber(lap.entryId()), lap.sinceMs(), lap.minimumMs(), clock.millis()));
        try {
            publisher.publishEvent(new LapIgnoredEvent(raceId, lap.entryId(), lap.sinceMs(), lap.minimumMs()));
        } catch (TaskRejectedException e) {
            // The audit queue is full: lose the row rather than the rest of this passing's handling
            log.warn("Race {}: could not audit the ignored lap by entry {}", raceId, lap.entryId(), e);
        }
    }

    /**
     * Asks whether an unmatched number belongs to a driver in another heat. A failed lookup is logged and read as
     * "no": the number is already marked as seen, so an error here must not stop it reaching the referee as unknown.
     */
    private Optional<WrongHeatDto> findWrongHeat(long raceId, String transponderNumber) {
        if (wrongHeatFinder == null) {
            return Optional.empty();
        }
        try {
            return wrongHeatFinder.find(raceId, transponderNumber);
        } catch (RuntimeException e) {
            log.warn("Race {}: could not tell whether transponder {} is a driver in the wrong heat",
                    raceId, transponderNumber, e);
            return Optional.empty();
        }
    }

    /**
     * Tells the referee when a car crosses the line before its turn in a stagger start. The car's turn is its start
     * offset on the race clock plus the track's start line to loop time, less {@link #JUMP_START_GRACE_MS} for the
     * delay between the clock and the decoder. Whether the early crossing counts, and what it does to the car's
     * window, is the format's {@link dev.monkeypatch.rctiming.domain.format.JumpStartRule}; the penalty is always the
     * referee's decision. The jump start is also
     * published as a {@link JumpStartDetectedEvent} for the audit log. Does nothing for any
     * other start. Runs on the timing thread.
     */
    private void checkJumpStart(long raceId, LiveRaceState state, long entryId, long elapsedMs) {
        RaceClockService.RacePlan plan = planOf(raceId);
        // An entry added after the state was made has no slot, so it is not judged against anyone else's
        if (plan.staggerIntervalMs() <= 0 || !state.hasStartOffset(entryId)) {
            return;
        }
        long earlyMs = state.earlyByMs(entryId, elapsedMs);
        if (earlyMs > JUMP_START_GRACE_MS && state.recordJumpStart(entryId, earlyMs)) {
            log.info("Race {}: entry {} crossed the line {} ms before its start", raceId, entryId, earlyMs);
            liveTimingHub.broadcastJumpStarts(raceId, state.jumpStarts());
            publisher.publishEvent(new JumpStartDetectedEvent(raceId, entryId, earlyMs));
        }
    }

    /** Whether the passing is a jump start, before the car's slot (see {@link LiveRaceState#isBeforeSlot}). */
    private boolean crossedBeforeSlot(LiveRaceState state, long entryId, long elapsedMs) {
        return state.isBeforeSlot(entryId, elapsedMs);
    }

    /**
     * In a stagger start a car's own time starts when it first crosses the line, if that is after its slot, so a
     * late car still gets its full race time. A crossing before the slot is a jump start (see
     * {@link #checkJumpStart}) and does not start the car's time; the next crossing does. How late is limited by
     * the format's max race window (see {@link RaceClockService.RacePlan#maxLateStartMs()}). Called for each passing that resolves to an entry, after
     * the jump start check, which judges the crossing against the slot. Does nothing for other starts. Timing thread.
     */
    private void settleStaggerStart(long raceId, LiveRaceState state, long entryId, long elapsedMs) {
        RaceClockService.RacePlan plan = planOf(raceId);
        if (plan.staggerIntervalMs() <= 0 || state.hasCrossedStart(entryId)) {
            return;
        }
        if (state.onStaggerCrossing(entryId, elapsedMs, plan.maxLateStartMs())) {
            log.debug("Race {}: entry {} first crossed the line after its slot, its time starts at {} ms",
                    raceId, entryId, state.startOffsetMs(entryId));
        }
    }

    /**
     * The cars that have jumped the start of a race in progress, for a referee screen that has just opened; empty
     * once the race has finished and its live state is released.
     */
    public List<JumpStartDto> jumpStartsOf(long raceId) {
        return peek(raceId).map(LiveRaceState::jumpStarts).orElse(List.of());
    }

    /** The entry's jump start in a race in progress if the referee has not yet dealt with it; otherwise empty. */
    public Optional<JumpStartDto> openJumpStart(long raceId, long entryId) {
        return peek(raceId).flatMap(state -> state.openJumpStart(entryId));
    }

    /**
     * Dismisses an entry's jump start, because the referee took no action or gave a penalty, and tells the referee
     * screens, which drop the alert but keep the entry's lozenge. Called from a request thread by
     * {@code RefereeService}, after its transaction commits. Does nothing if there is nothing open to dismiss.
     */
    public void dismissJumpStart(long raceId, long entryId) {
        peek(raceId).ifPresent(state -> {
            if (state.dismissJumpStart(entryId)) {
                liveTimingHub.broadcastJumpStarts(raceId, state.jumpStarts());
            }
        });
    }

    /**
     * Whether the entry's time on the track has run out, so the next lap it counts is its last. A timed race gives
     * each car the race's length from its own start; in a stagger start the cars leave one after another, so the
     * last car's window ends after the first car's.
     */
    private boolean windowEnded(long raceId, LiveRaceState state, Long entryId) {
        if (entryId == null) {
            return false;
        }
        RaceClockService.RacePlan plan = planOf(raceId);
        if (plan.lapTarget() != null) {
            // A race of a set number of laps: the lap that makes the target is the car's last
            return state.lapsCompleted(entryId) + 1 >= plan.lapTarget();
        }
        if (plan.durationMs() == null) {
            return false;
        }
        long elapsedMs = raceClockService.clockOf(raceId, RaceStatus.RUNNING, plan.durationMs()).elapsedMs();
        return elapsedMs >= plan.durationMs() + state.startOffsetMs(entryId);
    }

    /** Whether the last car to start has had its whole window: until then a car yet to cross the line may be racing. */
    private boolean allWindowsEnded(long raceId, LiveRaceState state) {
        RaceClockService.RacePlan plan = planOf(raceId);
        if (plan.lapTarget() != null) {
            // No clock to wait for: the race is over when every car that crossed the line has taken the flag
            return true;
        }
        if (plan.durationMs() == null) {
            return false;
        }
        long elapsedMs = raceClockService.clockOf(raceId, RaceStatus.RUNNING, plan.durationMs()).elapsedMs();
        return elapsedMs >= plan.durationMs() + state.lastStartOffsetMs();
    }

    private RaceClockService.RacePlan planOf(long raceId) {
        return plans.computeIfAbsent(raceId, id -> raceClockService.planOf(id).orElse(RaceClockService.RacePlan.NONE));
    }

    /**
     * Asks for the race to finish if a replay flagged the last car, as a live crossing would. Without it the finish
     * would wait for the next crossing, or the stall timeout if the cars have stopped. Runs on the caller's request
     * thread; {@code takeFinishRequest} lets only one caller through.
     */
    private void finishIfAllFlagged(long raceId, LiveRaceState state) {
        if (allWindowsEnded(raceId, state) && state.takeFinishRequest()) {
            publisher.publishEvent(new AllCarsFlaggedEvent(raceId));
        }
    }

    /** What a replay of earlier crossings is judged by: the race's length or lap target and how late a start may slip. */
    private LiveRaceState.ReplayRules replayRules(long raceId) {
        RaceClockService.RacePlan plan = planOf(raceId);
        return new LiveRaceState.ReplayRules(plan.durationMs(), plan.lapTarget(), plan.maxLateStartMs());
    }

    /** Gives a new state the race's jump start rule and the track's start line to loop time (#1038). */
    private void putStaggerRules(LiveRaceState state, long raceId) {
        RaceClockService.RacePlan plan = planOf(raceId);
        state.putStaggerRules(plan.jumpStartRule(), plan.startLineToLoopMs());
    }

    /** When each of the race's entries starts, in grid order, for a stagger start; none for any other start. */
    private Map<Long, Long> startOffsets(long raceId) {
        long intervalMs = planOf(raceId).staggerIntervalMs();
        Map<Long, Long> offsets = new HashMap<>();
        if (intervalMs > 0) {
            // The order the drivers are called in: grid position, an entry with none last, then by entry
            List<RaceEntry> inGridOrder = raceEntryRepository.findByRaceIdOrderByGridPosition(raceId).stream()
                    .sorted(Comparator
                            .comparing(RaceEntry::getGridPosition, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(RaceEntry::getEntryId))
                    .toList();
            for (int i = 0; i < inGridOrder.size(); i++) {
                offsets.put(inGridOrder.get(i).getEntryId(), i * intervalMs);
            }
        }
        return offsets;
    }

    /**
     * Counts a lap for a car by hand (#956) and rebroadcasts positions, as a decoder passing would: it starts a
     * rolling start's clock, can be the lap that takes the flag, and can end the race when every car has flagged.
     * The tap is stamped with the server clock. Must run on the timing thread ({@code ManualLapService} sees to it),
     * so it is handled in order with the decoder's passings.
     *
     * @param nowMicros the tap's time in UTC microseconds
     * @return what became of the tap; empty if the race has been released
     */
    public Optional<LiveRaceState.ManualTap> countManualLap(long raceId, long entryId, long nowMicros) {
        if (released.contains(raceId)) {
            return Optional.empty();
        }
        LiveRaceState state = stateFor(raceId);
        if (!state.hasRaceStart()) {
            raceClockService.startOf(raceId).ifPresent(start -> state.putRaceStart(start.startedAtMs(), start.rolling()));
        }
        raceClockService.onFirstPassing(raceId);
        // A rolling start's clock may have just started: take its start for the first tap's lap time
        raceClockService.startOf(raceId).ifPresent(start -> state.putRaceStart(start.startedAtMs(), start.rolling()));
        LiveRaceState.ManualTap tap = state.applyManualPassing(entryId, nowMicros / 1000L,
                nowMicros / 1000L, windowEnded(raceId, state, entryId));
        broadcastTiming(raceId, state);
        if (allWindowsEnded(raceId, state) && state.takeFinishRequest()) {
            publisher.publishEvent(new AllCarsFlaggedEvent(raceId));
        }
        return Optional.of(tap);
    }

    /** Whether the entry is in the race, for a hand tap: the state loads the race's entries. */
    public boolean hasEntry(long raceId, long entryId) {
        return stateFor(raceId).hasEntry(entryId);
    }

    /** Takes back the latest counted hand tap of a race (the one numbered {@code expectedTapId}, if given) and rebroadcasts positions; empty when it cannot be taken back. */
    public Optional<LiveRaceState.ManualTap> undoManualLap(long raceId, Long expectedTapId) {
        return peek(raceId).flatMap(state -> {
            Optional<LiveRaceState.ManualTap> undone = state.undoLastManual(expectedTapId);
            undone.ifPresent(t -> broadcastTiming(raceId, state));
            return undone;
        });
    }

    /** The hand taps made in a race so far; empty for a race with no live timing. */
    public List<LiveRaceState.ManualTap> manualTapsOf(long raceId) {
        return peek(raceId).map(LiveRaceState::manualTaps).orElse(List.of());
    }

    /**
     * Apply a marshal lap adjustment and rebroadcast positions.
     * Called by MarshalService after saving the MarshalAdjustment row.
     */
    public void applyMarshalAdjustment(long raceId, long entryId, int lapDelta, MarshalAdjustmentDto dto) {
        LiveRaceState state = stateFor(raceId);
        state.applyLapDelta(entryId, lapDelta);
        liveTimingHub.broadcastMarshalAdjustment(raceId, dto);
        broadcastTiming(raceId, state);
    }

    /**
     * The laps a car has in live timing; zero when the race has no live timing yet or the car has none. Read by
     * {@code MarshalService} so a lap is not taken off a car that has none.
     */
    public int liveLapsOf(long raceId, long entryId) {
        return peek(raceId).map(state -> state.lapsOf(entryId)).orElse(0);
    }

    /**
     * Takes a lap penalty off a car in live timing and rebroadcasts positions. Does nothing for a race with no live
     * timing; a penalty given after the finish is applied to the result instead.
     */
    public void applyLapPenalty(long raceId, long entryId, int laps) {
        peek(raceId).ifPresent(state -> {
            state.applyLapDelta(entryId, -laps);
            broadcastTiming(raceId, state);
        });
    }

    /**
     * Adds a time penalty to a car in live timing and rebroadcasts positions. Unlike {@link #applyLapPenalty} it makes
     * the race's state if none exists yet, so a penalty given before the first car crosses is not lost; callers
     * only call it for a race in progress. Called from a request thread by {@code RefereeService}, after its
     * transaction commits.
     *
     * @param penaltyMs milliseconds to add to the car's total time
     */
    public void applyTimePenalty(long raceId, long entryId, long penaltyMs) {
        LiveRaceState state = stateFor(raceId);
        state.applyTimePenalty(entryId, penaltyMs);
        broadcastTiming(raceId, state);
    }

    /**
     * Releases in-memory state for a finished race, freeing memory, and drops any passing for the race until it
     * is running again.
     * Idempotent — no-op if no state is present.
     */
    public void releaseState(long raceId) {
        released.add(raceId);
        plans.remove(raceId);
        synchronized (sendLock(raceId)) {
            lastSentDerived.remove(raceId);
        }
        sendLocks.remove(raceId);
        finishedSeen.remove(raceId);
        LiveRaceState removed = states.remove(raceId);
        if (removed != null && !removed.battles().isEmpty()) {
            liveTimingHub.broadcastBattles(raceId, List.of());
        }
        if (removed != null && !removed.jumpStarts().isEmpty()) {
            // Tells open referee screens to drop the alerts: they belong to the run that has ended
            liveTimingHub.broadcastJumpStarts(raceId, List.of());
        }
        if (removed != null && !removed.wrongHeats().isEmpty()) {
            liveTimingHub.broadcastWrongHeat(raceId, List.of());
        }
    }

    /**
     * A race going to RUNNING takes passings again. Done at once, not after the commit: the decoder lookup finds the
     * race as soon as the commit lands, which can be before an after-commit callback runs, and the passing would
     * then be dropped. If the start rolls back the race is not running, so no lookup finds it.
     */
    @EventListener
    public void onRaceStatusChanged(RaceStatusChangedEvent event) {
        if (event.getNewStatus() == RaceStatus.STOPPED) {
            peek(event.getRaceId()).ifPresent(st -> st.pauseStallClocks(System.currentTimeMillis()));
        }
        if (event.getNewStatus() == RaceStatus.GRID) {
            plans.remove(event.getRaceId());
            finishedSeen.remove(event.getRaceId());
        }
        if (event.getNewStatus() == RaceStatus.RUNNING) {
            released.remove(event.getRaceId());
            // A resume after a stop must not count the pause against the cars
            peek(event.getRaceId()).ifPresent(st -> st.restartStallClocks(System.currentTimeMillis()));
            // Swaps and bump-ups edit the grid after a board may already have built the state; the start is final
            LiveRaceState state = states.get(event.getRaceId());
            if (state != null) {
                Map<Long, Integer> grid = new HashMap<>();
                raceEntryRepository.findByRaceIdOrderByGridPosition(event.getRaceId())
                        .forEach(re -> grid.put(re.getEntryId(), re.getGridPosition()));
                state.replaceStartPositions(grid);
                // The entries or the club's minimum lap may have changed since the state was made
                state.putMinLaps(lapThresholdQuery.minimumLapsForRace(event.getRaceId()));
                // A state built before the grid was final may have no stagger slots; settled starts are kept
                if (!state.isStaggered()) {
                    state.putStartOffsets(startOffsets(event.getRaceId()));
                }
                // The format or track may have been edited since the state was made
                putStaggerRules(state, event.getRaceId());
            }
        }
    }

    /** The drivers seen in this race who are not in it, with what has been decided; empty once the race is released. */
    public List<WrongHeatDto> wrongHeatsOf(long raceId) {
        return peek(raceId).map(LiveRaceState::wrongHeats).orElse(List.of());
    }

    /** The wrong-heat flag for a number in a race in progress, if one was raised. */
    public Optional<WrongHeatDto> wrongHeatOf(long raceId, String transponderNumber) {
        return peek(raceId).flatMap(state -> state.wrongHeatOf(transponderNumber));
    }

    /**
     * Records an official's decision on a wrong-heat flag and tells the screens. Called from a request thread by
     * {@code TransponderLinkService} once the decision's transaction has committed.
     */
    public void decideWrongHeat(long raceId, String transponderNumber, WrongHeatDto.Status status) {
        peek(raceId).ifPresent(state -> {
            if (state.setWrongHeatStatus(transponderNumber, status)) {
                liveTimingHub.broadcastWrongHeat(raceId, state.wrongHeats());
            }
        });
    }

    /**
     * Makes a driver added to a race in progress known to its live timing: name, car number and grid place, so they
     * are ranked and shown like the others once their laps are credited. Called from a request thread after the
     * entry has been saved on the race.
     */
    public void addLateEntry(long raceId, long entryId) {
        LiveRaceState state = stateFor(raceId);
        PublicNames.Snapshot names = PublicNames.snapshotFrom(competitorRepository);
        raceEntryRepository.findByRaceIdAndEntryId(raceId, entryId)
                .ifPresent(raceEntry -> loadEntry(state, names, raceEntry));
        // The new driver needs a minimum lap too
        state.putMinLaps(lapThresholdQuery.minimumLapsForRace(raceId));
    }

    /**
     * Links an unknown transponder to an entry for the given race.
     * Retroactively credits all passings from that transponder since race start and
     * broadcasts updated positions via STOMP. Called from a request thread (the referee's
     * unknown-transponder flow) by {@code TransponderLinkService}; the link lives in memory only and
     * takes priority over the entries' own transponder numbers for the rest of the race.
     *
     * @return the positions after the credit, as broadcast
     */
    public List<LiveTimingRowDto> linkTransponder(
            long raceId, String transponderNumber, long entryId) {
        LiveRaceState state = stateFor(raceId);
        List<LiveTimingRowDto> positions =
                state.retroactiveLinkTransponder(transponderNumber, entryId, replayRules(raceId));
        sendRows(raceId, positions);
        liveTimingHub.broadcastBattles(raceId, state.advanceBattles(positions));
        liveTimingHub.broadcastJumpStarts(raceId, state.jumpStarts());
        finishIfAllFlagged(raceId, state);
        return positions;
    }

    /**
     * Moves a linked number to another entry, or back to unknown when {@code entryId} is null, and broadcasts the
     * new order (#1034). Runs after the caller's transaction commits; see {@link LiveRaceState#relinkTransponder}.
     */
    public List<LiveTimingRowDto> relinkTransponder(long raceId, String transponderNumber, Long entryId) {
        LiveRaceState state = stateFor(raceId);
        List<LiveTimingRowDto> positions = state.relinkTransponder(transponderNumber, entryId, replayRules(raceId));
        sendRows(raceId, positions);
        liveTimingHub.broadcastBattles(raceId, state.advanceBattles(positions));
        liveTimingHub.broadcastJumpStarts(raceId, state.jumpStarts());
        finishIfAllFlagged(raceId, state);
        return positions;
    }

    /** Swaps the laps of two drivers who carried each other's transponders and broadcasts the order (#1034). */
    public List<LiveTimingRowDto> swapTransponders(long raceId, long entryA, long entryB) {
        LiveRaceState state = stateFor(raceId);
        List<LiveTimingRowDto> positions = state.swapTransponders(entryA, entryB, replayRules(raceId));
        sendRows(raceId, positions);
        liveTimingHub.broadcastBattles(raceId, state.advanceBattles(positions));
        liveTimingHub.broadcastJumpStarts(raceId, state.jumpStarts());
        finishIfAllFlagged(raceId, state);
        return positions;
    }

    /**
     * Returns the count of lapHistory entries matching the given transponder number.
     * Used by TransponderLinkService to report lapsCredited before linking.
     */
    public int countPassingsForTransponder(long raceId, String transponderNumber) {
        LiveRaceState state = stateFor(raceId);
        return state.countPassingsForTransponder(transponderNumber);
    }

    /**
     * Pre-loads each entry's competitor name into the given state so calculatePositions()
     * can include driver names without hitting the DB on every lap. It is the public name (#265): live timing
     * goes to anonymous screens and the live feed.
     */
    private void loadEntryNames(long raceId, LiveRaceState state) {
        PublicNames.Snapshot names = PublicNames.snapshotFrom(competitorRepository);
        for (RaceEntry raceEntry : raceEntryRepository.findByRaceIdOrderByGridPosition(raceId)) {
            loadEntry(state, names, raceEntry);
        }
    }

    /** Puts one race entry's car number, grid place, name and not-racing mark into the state. */
    private void loadEntry(LiveRaceState state, PublicNames.Snapshot names, RaceEntry raceEntry) {
        state.putEntryCarNumber(raceEntry.getEntryId(),
                raceEntry.getCarNumber() == null ? null : raceEntry.getCarNumber().toString());
        state.putEntryStartPosition(raceEntry.getEntryId(), raceEntry.getGridPosition());
        Optional<Entry> entry = entryRepository.findById(raceEntry.getEntryId());
        state.setNotRacing(raceEntry.getEntryId(), raceEntry.isDns()
                || entry.map(e -> e.getStatus() == EntryStatus.WITHDRAWN).orElse(false));
        entry.map(Entry::getCompetitorId)
                .flatMap(competitorRepository::findById)
                .ifPresent(competitor -> state.putEntryName(raceEntry.getEntryId(),
                        names.of(competitor.getId(), competitor.getDisplayName(), raceEntry.getCarNumber())));
    }

    /**
     * Resolves a transponder number to an entry ID for the given race. Either the entry's primary
     * or its secondary transponder matches (L6). Numbers are unique only within a race, so the
     * same number in another event never matters.
     *
     * <p>When the number belongs to more than one entry in this race it is ambiguous: no entry is
     * credited and the passing is treated as unknown, so a referee links it through the
     * unknown-transponder flow. Withdrawn entries never match.
     *
     * <p>Does NOT check runtime links — callers must check state.getRuntimeLink() first.
     *
     * <p>A database fault is not caught here: treating it as "unknown transponder" would send a referee to
     * link a passing that was never the transponder's fault. It reaches {@code DecoderListener}, which logs
     * the lost passing and carries on with the next one.
     */
    private Long resolveEntryId(long raceId, String transponderNumber) {
        // One query for the race's entries, one for their transponders: this runs on every passing
        List<Long> entryIds = raceEntryRepository.findByRaceIdOrderByGridPosition(raceId).stream()
                .map(RaceEntry::getEntryId)
                .toList();
        Set<Long> matches = new LinkedHashSet<>();
        for (Entry entry : entryRepository.findAllById(entryIds)) {
            if (entry.getStatus() != EntryStatus.WITHDRAWN
                    && entry.hasTransponder(transponderNumber)) {
                matches.add(entry.getId());
            }
        }
        if (matches.size() == 1) {
            return matches.iterator().next();
        }
        if (matches.size() > 1) {
            log.warn("Transponder {} matches entries {} in race {} — not credited, flagged as unknown",
                    transponderNumber, matches, raceId);
        }
        return null;
    }
}
