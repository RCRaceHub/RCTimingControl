package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.format.JumpStartRule;
import dev.monkeypatch.rctiming.domain.race.RaceOrder;
import dev.monkeypatch.rctiming.domain.racecontrol.TransponderLinkService;
import dev.monkeypatch.rctiming.domain.result.DeadHeat;
import dev.monkeypatch.rctiming.domain.result.ResultSnapshotService;
import dev.monkeypatch.rctiming.timing.dto.JumpStartDto;
import dev.monkeypatch.rctiming.timing.dto.WrongHeatDto;
import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;
import dev.monkeypatch.rctiming.timing.battle.BattleTracker;
import dev.monkeypatch.rctiming.query.boards.RaceHighlights;
import dev.monkeypatch.rctiming.timing.dto.LinkedTransponderDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Per-race in-memory position model. Live positions are never written to the database during a race.
 * NOT a Spring bean — one instance per raceId, held in LapTimingService.states ConcurrentHashMap.
 *
 * <p>All mutating methods are synchronized on {@code this}: the timing thread changes the state while
 * request threads read it and link transponders.
 * Position recalculation is O(n log n) over typically ≤40 entries — negligible latency.
 *
 * <p>Gaps are the difference between last passing times, and are given only between cars on the same lap.
 *
 * <p><strong>Units.</strong> Every time here is in milliseconds, from the passing's
 * {@code rtcTimeMicros / 1000}. {@code lastPassingTimeMs} is a wall-clock time, not a lap time, and
 * {@code 0} means the car has not passed yet: {@link #creditLap} uses that to tell a first passing, which
 * has no lap time, from a later one. So a car whose first passing landed exactly on the epoch would lose
 * that one lap time, which cannot happen with a decoder clock.
 */
public class LiveRaceState {

    /** The default for {@link #setStalledAfterLaps}. */
    public static final int DEFAULT_STALLED_AFTER_LAPS = 4;
    /** The shortest a car is left before it is judged stopped, whatever its lap time. */
    static final long MIN_STALLED_MS = 20_000L;

    final Map<Long, LiveRacePosition> positions = new HashMap<>();
    final List<LapPassingEvent> lapHistory = new ArrayList<>();
    final Set<String> seenUnknownTransponders = new HashSet<>();
    /** Transponders of drivers who are in another heat, by number, in the order they were first seen. */
    final Map<String, WrongHeatDto> wrongHeat = new LinkedHashMap<>();
    /** Runtime links: transponderNumber → entryId, populated by retroactiveLinkTransponder. */
    final Map<String, Long> runtimeLinks = new HashMap<>();
    /** The transponder numbers that have credited a lap or a first passing to each entry, for {@link #relinkRefusal}. */
    private final Map<Long, Set<String>> creditedNumbers = new HashMap<>();
    /** Entries whose lap count a marshal has adjusted, which a relink or swap would lose (#1034). */
    private final Set<Long> adjustedLaps = new HashSet<>();
    /** Crossings kept in the history but never counted (a jump start), which a replay must skip. */
    private final Set<LapPassingEvent> ignoredPassings = new HashSet<>();
    /** How many crossings of each transponder number the race has seen, so a count is not a scan of the history. */
    private final Map<String, Integer> passingCounts = new HashMap<>();
    /** Share of a car's typical lap within which a hand tap and a decoder crossing are taken as one crossing. */
    static final double DUPLICATE_WINDOW_LAP_SHARE = 0.4;
    /** Entry display names: entryId → "First Last", populated by LapTimingService on state creation. */
    final Map<Long, String> entryNames = new HashMap<>();
    /** Entry car numbers for this race: entryId → car number; an entry with none recorded has no key. */
    final Map<Long, String> entryCarNumbers = new HashMap<>();
    /** Each entry's 1-based grid place for this race, which the boards compare with its place in the order. */
    final Map<Long, Integer> entryStartPositions = new HashMap<>();
    /**
     * Fastest lap recorded across ALL entries this race session. It is never cleared: a lap removed by a
     * marshal adjustment or a penalty still counts, since those change lap counts, not lap times.
     */
    Long overallBestLapMs = null;
    /** Spots the race's on-track battles from each update of the order (#505). */
    private final BattleTracker battleTracker;
    /** Whether equal laps and time share a place; see {@link #setSharedPlacesOnTies}. */
    private volatile boolean sharedPlacesOnTies;
    /** The battles as of the last update, for a client that connects between updates. */
    private List<BattleGroupDto> battles = List.of();
    /** Shortest lap that counts, by entry id (TRACK-02); an entry not listed has none. Set once, at state creation. */
    final Map<Long, Long> minLapMs = new HashMap<>();
    /** Server time, in epoch milliseconds, of the last passing that counted a lap; null before the first (TRACK-03). */
    Long lastLapCreditedAtMs = null;
    /** Decoder time, in milliseconds, of the first passing from an entry in the race; 0 until one crosses. */
    private long firstCrossingMs;
    /** When the race started, in epoch milliseconds; 0 until known. A rolling start counts from the first crossing. */
    private long startedAtMs;
    /** Whether the race starts rolling, so total times run from {@link #firstCrossingMs} rather than the start. */
    private boolean rollingStart;
    /** Server time, in epoch milliseconds, when the first car took the flag; null until one has. */
    Long firstFlaggedAtMs = null;
    /** Server time, in epoch milliseconds, of each entry's last passing that counted a lap, for {@link #isStalled}. */
    private final Map<Long, Long> lastCountedAtMs = new HashMap<>();
    /** How many of its own average laps a car may go without a counted lap before it is judged stopped; 0 for never. */
    /** The server time of the latest passing handled, which {@link #takeFinishRequest} judges the cars against. */
    private long lastPassingNowMs;
    /** Server time the race was stopped, or null while it runs: the cars are judged as of then, not by the pause. */
    private Long pausedAtMs;
    /** How many of its own average laps a car may go without a counted lap before it is judged stopped; 0 for never. */
    private int stalledAfterLaps = DEFAULT_STALLED_AFTER_LAPS;
    /** Entries that have taken the flag: the lap that counted after the clock ran out was their last. */
    final Set<Long> flagged = new HashSet<>();
    /** Entries that are not racing (marked DNS, or withdrawn), which the end of the race never waits for. */
    private final Set<Long> notRacing = new HashSet<>();
    /**
     * When each entry's own time on the track starts, in milliseconds after the race clock starts: a stagger start
     * sends the cars off one at a time, so each has its own window. It starts as the car's slot and is moved to the car's
     * first crossing after its slot once that is seen (see {@link #onStaggerCrossing}).
     */
    final Map<Long, Long> startOffsetMs = new HashMap<>();
    /** Entries in a stagger start whose first crossing has been seen, so their start offset is settled. */
    final Set<Long> crossedStart = new HashSet<>();
    /** Each entry's slot as first given, so a start settled from a crossing can be put back (see {@link #resetStart}). */
    private final Map<Long, Long> slotMs = new HashMap<>();
    /** The stops of this race so far as [stopped, resumed] in epoch milliseconds, which a replay takes off the clock. */
    private final List<long[]> pauses = new ArrayList<>();
    /** What a stagger start does with a car that crosses before its turn (#1038). */
    private JumpStartRule jumpStartRule = JumpStartRule.LOSE_EARLY_LAP;
    /** How long a car takes from the start line to the timing loop, in milliseconds (#1038). */
    private long startLineToLoopMs;
    /** Whether the race starts staggered, so a car's total time and its rank run from its own first crossing. */
    private boolean staggered;
    /** Whether the finish has been asked for, so it is asked for once. */
    boolean finishRequested = false;
    /** Whether the race was ended by its maximum race window, so cars not yet flagged did not finish. */
    private boolean cutOff = false;
    /** Entries that crossed the line before their turn in a stagger start: entryId → how early the first crossing was. */
    final Map<Long, Long> jumpStartEarlyMs = new LinkedHashMap<>();
    /** Jump starts the referee has taken no action on. */
    final Set<Long> jumpStartDismissed = new HashSet<>();
    /** Seconds the referee added to an entry's time, in milliseconds, summed; an entry with none has no key. */
    final Map<Long, Long> timePenaltyMs = new HashMap<>();

    /** Milliseconds within which a hand tap that repeats a decoder passing, or another tap, is dropped as a duplicate. */
    private long manualDuplicateWindowMs = 3_000L;
    /** Hand taps in the order made, with what is needed to take each back; kept for the race's life. */
    private final List<ManualTapRecord> manualTaps = new ArrayList<>();

    public LiveRaceState() {
        this(BattleTracker.Settings.defaults());
    }

    /** @param battleSettings the club's battle thresholds (#505) */
    public LiveRaceState(BattleTracker.Settings battleSettings) {
        this.battleTracker = new BattleTracker(battleSettings);
    }

    /**
     * Whether cars on the same laps with the same last crossing share a place (1, 1, 3), as the rule books say for an
     * equal time, rather than the earlier-sorted one taking the place. On when the club cuts times to hundredths,
     * where a dead heat can really happen. Takes effect from the next order worked out.
     */
    public void setSharedPlacesOnTies(boolean shared) {
        this.sharedPlacesOnTies = shared;
    }

    /** Applies changed battle thresholds from the next update. */
    public void setBattleSettings(BattleTracker.Settings battleSettings) {
        battleTracker.setSettings(battleSettings);
    }

    /**
     * Sets when the race started, for each row's total time. Called at state creation time.
     *
     * @param startedAtMs epoch milliseconds the race started, 0 when unknown
     * @param rolling     whether the start is rolling, which counts from the first car's crossing instead
     */
    public synchronized void putRaceStart(long startedAtMs, boolean rolling) {
        this.startedAtMs = startedAtMs;
        this.rollingStart = rolling;
    }

    /** Whether {@link #putRaceStart} has been given a start, so a state made before the race started can be topped up. */
    public synchronized boolean hasRaceStart() {
        return startedAtMs > 0;
    }

    /** Returns the runtime-linked entryId for this transponder, or null if not linked. */
    public synchronized Long getRuntimeLink(String transponderNumber) {
        return runtimeLinks.get(transponderNumber);
    }

    /**
     * Whether the entry has passed the line in this race, on any number. {@code TransponderLinkService} asks before
     * linking: a transponder is never changed during a race, so a second number for such a car is another car's or a
     * spare, and crediting it would count the entry twice.
     */
    public synchronized boolean isBeingTimed(long entryId) {
        LiveRacePosition pos = positions.get(entryId);
        return pos != null && pos.getLastPassingTimeMs() > 0;
    }

    /**
     * The entries that have passed the line in this race, on any number. Transponder hints leave them out: a car
     * already being timed is not the owner of a number that has just turned up (see {@link #isBeingTimed}).
     */
    public synchronized Set<Long> timedEntryIds() {
        Set<Long> ids = new HashSet<>();
        positions.forEach((entryId, pos) -> {
            if (pos.getLastPassingTimeMs() > 0) {
                ids.add(entryId);
            }
        });
        return ids;
    }

    /** Sets when each entry starts, in milliseconds after the race clock starts. Called at state creation time. */
    public synchronized void putStartOffsets(Map<Long, Long> offsets) {
        startOffsetMs.putAll(offsets);
        slotMs.putAll(offsets);
        staggered = !startOffsetMs.isEmpty();
    }

    /**
     * Sets the format's jump start rule and the track's start line to loop time for a stagger start (#1038). Called
     * with {@link #putStartOffsets} when the state is made.
     */
    public synchronized void putStaggerRules(JumpStartRule rule, long startLineToLoopMs) {
        this.jumpStartRule = JumpStartRule.orDefault(rule);
        this.startLineToLoopMs = Math.max(0, startLineToLoopMs);
    }

    /**
     * Each car's window end on the race clock in a stagger start: its start offset plus the race length. Empty when
     * the race is not staggered or has no length (#1038).
     */
    public synchronized Map<Long, Long> windowEndsMs(Long durationMs) {
        if (!staggered || durationMs == null) {
            return Map.of();
        }
        Map<Long, Long> ends = new HashMap<>();
        startOffsetMs.forEach((entryId, start) -> ends.put(entryId, start + durationMs));
        return ends;
    }

    /**
     * Whether the race is a stagger start, so each car is timed from its own start (its first counted crossing)
     * and not from the race start.
     */
    public synchronized boolean isStaggered() {
        return staggered;
    }

    /**
     * When the entry's own time on the track starts, in milliseconds after the race clock starts. An entry added to
     * the race after the offsets were set is taken as the last to start, so it is never flagged before its time.
     */
    public synchronized long startOffsetMs(long entryId) {
        Long offset = startOffsetMs.get(entryId);
        return offset != null ? offset : lastStartOffsetMs();
    }

    /**
     * Settles an entry's own start in a stagger start at its first crossing of the line at or after its slot: its time
     * on the track runs from then, not from its slot, when it crossed after its slot (a late start, limited by
     * {@code maxLateMs}). A crossing early (see {@code isEarly}) is a jump start, which the referee is told of
     * separately; what it does to the car's start depends on the {@link JumpStartRule}. {@code LOSE_EARLY_LAP} leaves
     * the start open for the next crossing, {@code COUNT_AND_PENALISE} settles it at the slot with this crossing, and
     * {@code KEEP_SLOT_WINDOW} leaves it open for the next crossing but then keeps the slot. A crossing within the
     * start line to loop time after the slot is on time. Does nothing for an entry with no slot.
     *
     * @param elapsedMs  the race clock at the crossing, in milliseconds
     * @param maxLateMs  the most a car's start may slip past its slot, or null for no limit
     * @return true if this crossing moved the entry's start
     */
    public synchronized boolean onStaggerCrossing(long entryId, long elapsedMs, Long maxLateMs) {
        Long slot = startOffsetMs.get(entryId);
        if (slot == null) {
            return false;
        }
        if (isEarly(slot, elapsedMs)) {
            if (jumpStartRule == JumpStartRule.COUNT_AND_PENALISE) {
                crossedStart.add(entryId);
            }
            return false;
        }
        if (!crossedStart.add(entryId)) {
            return false;
        }
        // A jump-started car keeps its slot under KEEP_SLOT_WINDOW however late its next crossing is
        boolean keepsSlot = jumpStartRule == JumpStartRule.KEEP_SLOT_WINDOW && jumpStartEarlyMs.containsKey(entryId);
        if (keepsSlot || elapsedMs <= slot + startLineToLoopMs) {
            return false;
        }
        // The car left its line startLineToLoopMs before the crossing
        long start = elapsedMs - startLineToLoopMs;
        start = maxLateMs == null ? start : Math.min(start, slot + maxLateMs);
        startOffsetMs.put(entryId, start);
        return start != slot;
    }

    /** Whether a crossing is before the car's turn: earlier than the slot plus the loop time, less the grace. */
    private boolean isEarly(long slot, long elapsedMs) {
        return elapsedMs < slot + startLineToLoopMs - LapTimingService.JUMP_START_GRACE_MS;
    }

    /**
     * When a crossing at {@code elapsedMs} by an entry is a jump start, how early it was in milliseconds, or 0 if it is
     * on time or the entry has no slot. Used for the referee's flag (#1038: the measure includes the start line to loop
     * time).
     */
    public synchronized long earlyByMs(long entryId, long elapsedMs) {
        Long slot = startOffsetMs.get(entryId);
        return slot == null ? 0 : Math.max(0, slot + startLineToLoopMs - elapsedMs);
    }

    /**
     * Whether a crossing at {@code elapsedMs} is a jump start whose lap is not counted in a stagger start: the entry
     * has a slot, has not yet had its start settled and crossed early (see {@link #onStaggerCrossing}). Such a
     * crossing does not count towards the car's laps, so its first lap starts at its next crossing. Under
     * {@link JumpStartRule#COUNT_AND_PENALISE} no crossing is left out: the early one is the car's start.
     */
    public synchronized boolean isBeforeSlot(long entryId, long elapsedMs) {
        Long slot = startOffsetMs.get(entryId);
        return jumpStartRule != JumpStartRule.COUNT_AND_PENALISE && slot != null && !crossedStart.contains(entryId)
                && isEarly(slot, elapsedMs);
    }

    /** Keeps a passing in the race's history without crediting it to any car (see {@link #isBeforeSlot}). */
    public synchronized void recordIgnoredPassing(LapPassingEvent event, long nowMs) {
        lapHistory.add(event);
        ignoredPassings.add(event);
        passingCounts.merge(event.transponderNumber(), 1, Integer::sum);
        lastPassingNowMs = nowMs;
    }

    /** Whether the entry's first crossing has been seen, so its start is settled (see {@link #onStaggerCrossing}). */
    public synchronized boolean hasCrossedStart(long entryId) {
        return crossedStart.contains(entryId);
    }

    /** Whether the entry has a slot in the stagger; false for an entry added after the offsets were set. */
    public synchronized boolean hasStartOffset(long entryId) {
        return startOffsetMs.containsKey(entryId);
    }

    /**
     * When the last car starts, in milliseconds after the race clock starts; 0 when they all start together. It
     * follows the cars' settled starts.
     */
    public synchronized long lastStartOffsetMs() {
        return startOffsetMs.values().stream().mapToLong(Long::longValue).max().orElse(0L);
    }

    /**
     * Notes that an entry crossed the line {@code earlyMs} before its start. Only the entry's first early crossing is
     * kept, so the referee is told once. Returns true if this is that first crossing.
     */
    public synchronized boolean recordJumpStart(long entryId, long earlyMs) {
        return jumpStartEarlyMs.putIfAbsent(entryId, earlyMs) == null;
    }

    /** The entry's jump start if it has one the referee has not yet dealt with; empty if none, or already dismissed. */
    public synchronized Optional<JumpStartDto> openJumpStart(long entryId) {
        if (jumpStartDismissed.contains(entryId)) {
            return Optional.empty();
        }
        return jumpStarts().stream().filter(j -> j.entryId() == entryId).findFirst();
    }

    /**
     * Notes that the referee dealt with an entry's jump start, so the alert goes but the entry stays listed.
     *
     * @return true if the entry had an open jump start; false if it has none, or it was already dismissed
     */
    public synchronized boolean dismissJumpStart(long entryId) {
        return jumpStartEarlyMs.containsKey(entryId) && jumpStartDismissed.add(entryId);
    }

    /** The entries that have jumped the start so far, in the order they did, with names and car numbers. */
    public synchronized List<JumpStartDto> jumpStarts() {
        List<JumpStartDto> result = new ArrayList<>(jumpStartEarlyMs.size());
        jumpStartEarlyMs.forEach((entryId, earlyMs) -> result.add(new JumpStartDto(entryId,
                entryNames.getOrDefault(entryId, "Entry " + entryId), entryCarNumbers.get(entryId), earlyMs,
                jumpStartDismissed.contains(entryId))));
        return result;
    }

    /**
     * Notes a transponder seen in a race its driver is not in. Only the first sighting is kept, so the officials are
     * told once; a later decision on the flag is not undone by the number passing again.
     *
     * @return true if the number had no flag until now
     */
    public synchronized boolean recordWrongHeat(WrongHeatDto flag) {
        return wrongHeat.putIfAbsent(flag.transponderNumber(), flag) == null;
    }

    /** The wrong-heat flag for the number, if one was raised in this race. */
    public synchronized Optional<WrongHeatDto> wrongHeatOf(String transponderNumber) {
        return Optional.ofNullable(wrongHeat.get(transponderNumber));
    }

    /**
     * Records an official's decision on a flag.
     *
     * @return true if the number has a flag whose status changed
     */
    public synchronized boolean setWrongHeatStatus(String transponderNumber, WrongHeatDto.Status status) {
        WrongHeatDto flag = wrongHeat.get(transponderNumber);
        if (flag == null || flag.status() == status) {
            return false;
        }
        wrongHeat.put(transponderNumber, flag.withStatus(status));
        return true;
    }

    /** The wrong-heat flags raised so far, in the order they were, with how many passings each number has made. */
    public synchronized List<WrongHeatDto> wrongHeats() {
        return wrongHeat.values().stream()
                .map(f -> f.withPassings(countPassingsForTransponder(f.transponderNumber())))
                .toList();
    }

    /**
     * Replaces the shortest lap that counts for each entry. Called by LapTimingService when the state is made, when a
     * driver is added to the race and when it starts or resumes.
     */
    public synchronized void putMinLaps(Map<Long, Long> minimums) {
        minLapMs.clear();
        minLapMs.putAll(minimums);
    }

    /**
     * A decoder crossing left out because it came sooner than the car's minimum lap (#1193).
     *
     * @param sinceMs   milliseconds since the car's last counted crossing
     * @param minimumMs the car's minimum lap in milliseconds
     */
    public record ShortLap(long entryId, long sinceMs, long minimumMs) {}

    /** What the latest {@code applyLapPassing} left out as too short; null otherwise. */
    private ShortLap shortLap;

    /**
     * The crossing the latest {@code applyLapPassing} ignored as too short, once. Replays after a transponder link do
     * not report, as their crossings were not live. Called on the timing thread straight after the passing.
     */
    public synchronized Optional<ShortLap> takeShortLap() {
        Optional<ShortLap> taken = Optional.ofNullable(shortLap);
        shortLap = null;
        return taken;
    }

    /** Stores a display name for an entry. Called by LapTimingService at state creation time. */
    public synchronized void putEntryName(long entryId, String displayName) {
        entryNames.put(entryId, displayName);
    }

    /** Stores an entry's car number for this race, shown beside its position. A null number is ignored. */
    public synchronized void putEntryCarNumber(long entryId, String carNumber) {
        if (carNumber != null) {
            entryCarNumbers.put(entryId, carNumber);
        }
    }

    /** Stores an entry's 1-based grid position for this race, which the boards compare with its place. Null is ignored. */
    public synchronized void putEntryStartPosition(long entryId, Integer startPosition) {
        if (startPosition != null) {
            entryStartPositions.put(entryId, startPosition);
        }
    }

    /** Replaces every entry's grid place, for when the grid was edited after this state was built. */
    public void replaceStartPositions(Map<Long, Integer> startPositions) {
        entryStartPositions.clear();
        startPositions.forEach(this::putEntryStartPosition);
    }

    /** As {@link #applyLapPassing(LapPassingEvent, Long, long)}, at the server's current time. */
    public boolean applyLapPassing(LapPassingEvent event, Long entryId) {
        return applyLapPassing(event, entryId, System.currentTimeMillis());
    }

    /**
     * Apply a lap passing event. Returns true if this is the first sighting of an unknown transponder.
     * If entryId is null, the transponder is unknown — tracked in seenUnknownTransponders.
     * All mutations are synchronized. {@code nowMs} is the server's clock when the passing arrived; it is kept when
     * the passing counts a lap, for the last lap timeout.
     */
    public synchronized boolean applyLapPassing(LapPassingEvent event, Long entryId, long nowMs) {
        return applyLapPassing(event, entryId, nowMs, false);
    }

    /**
     * As {@link #applyLapPassing(LapPassingEvent, Long, long)}, for a race with a length, where the car's time on
     * the track may have run out. When {@code windowEnded}, the passing that counts a lap is the car's last: it has
     * taken the flag, and its later passings are kept in the history but not counted. A passing too soon to count
     * (TRACK-02) does not flag the car, and neither does a first passing, which only starts timing the first lap.
     */
    public synchronized boolean applyLapPassing(LapPassingEvent event, Long entryId, long nowMs,
                                                boolean windowEnded) {
        shortLap = null;
        lapHistory.add(event);
        passingCounts.merge(event.transponderNumber(), 1, Integer::sum);
        lastPassingNowMs = nowMs;
        long passingTimeMs = event.rtcTimeMicros() / 1000L;

        if (entryId == null) {
            // Unknown transponder — track first sighting
            return seenUnknownTransponders.add(event.transponderNumber());
        }

        LiveRacePosition pos = positions.computeIfAbsent(entryId, id -> {
            LiveRacePosition p = new LiveRacePosition();
            p.setEntryId(id);
            return p;
        });

        if (firstCrossingMs == 0) {
            firstCrossingMs = passingTimeMs;
        }
        if (flagged.contains(entryId)) {
            return false;
        }
        creditedNumbers.computeIfAbsent(entryId, id -> new HashSet<>()).add(event.transponderNumber());
        if (absorbIntoManualLap(pos, passingTimeMs)) {
            return false;
        }
        pos.lastDecoderPassingMs = passingTimeMs;
        if (creditLap(pos, passingTimeMs)) {
            lastLapCreditedAtMs = nowMs;
            lastCountedAtMs.put(entryId, nowMs);
            if (windowEnded && pos.getLapsCompleted() > 0) {
                flagged.add(entryId);
                if (firstFlaggedAtMs == null) {
                    firstFlaggedAtMs = nowMs;
                }
            }
        } else {
            // creditLap refuses only a passing inside the car's minimum lap
            shortLap = new ShortLap(entryId, Math.max(0, passingTimeMs - pos.getLastPassingTimeMs()),
                    minLapMs.get(entryId));
        }

        return false;
    }

    /** The entry's display name for this race, or null if it is not one of the race's entries. */
    public synchronized String entryName(long entryId) {
        return entryNames.get(entryId);
    }

    /** The entry's car number for this race, or null if it has none recorded. */
    public synchronized String entryCarNumber(long entryId) {
        return entryCarNumbers.get(entryId);
    }

    /** Whether the entry is one of the race's entries, so a hand tap can be credited to it. */
    public synchronized boolean hasEntry(long entryId) {
        return entryNames.containsKey(entryId);
    }

    /** Sets the window for {@link #applyManualPassing}; zero or less turns duplicate dropping off. */
    public synchronized void setManualDuplicateWindowMs(long windowMs) {
        this.manualDuplicateWindowMs = Math.max(0, windowMs);
    }

    /**
     * A decoder passing that arrives just after a hand tap for the same car is the same crossing seen twice: the
     * tap already counted the lap, so the passing only corrects the car's time to the decoder's and its next lap is
     * timed from there. Returns whether the passing was absorbed. Caller holds the lock.
     */
    private boolean absorbIntoManualLap(LiveRacePosition pos, long passingTimeMs) {
        long tap = pos.lastManualPassingMs;
        if (tap <= 0 || manualDuplicateWindowMs <= 0 || Math.abs(passingTimeMs - tap) >= duplicateWindowMs(pos)) {
            return false;
        }
        pos.setLastPassingTimeMs(passingTimeMs);
        pos.lastDecoderPassingMs = passingTimeMs;
        pos.lastManualPassingMs = 0;
        pos.afterManual = false;
        return true;
    }

    /** What became of a hand tap. */
    public enum ManualOutcome {
        /** The lap was counted. */
        COUNTED,
        /** Dropped: the decoder, or an earlier tap, counted this car's crossing within the duplicate window. */
        DUPLICATE,
        /** Dropped: the car has already taken the flag. */
        ALREADY_FLAGGED
    }

    /** One hand tap as the counter sees it in the recent list; {@code lapsAfter} is the car's laps once counted. */
    public record ManualTap(long id, long entryId, long atMs, ManualOutcome outcome, boolean undone, int lapsAfter) {
    }

    /** A tap with what taking it back needs. Mutable; the lock guards it. */
    private static final class ManualTapRecord {
        final long id;
        final long entryId;
        final long atMs;
        final ManualOutcome outcome;
        final int lapsAfter;
        boolean undone;
        long prevLastPassingMs;
        long prevFirstPassingMs;
        long prevLastManualMs;
        boolean prevAfterManual;
        boolean addedLapTime;
        boolean setFlag;
        long creditedAtMs;
        Long prevFirstFlaggedAtMs;
        Long prevLastLapCreditedAtMs;

        ManualTapRecord(long id, long entryId, long atMs, ManualOutcome outcome, int lapsAfter) {
            this.id = id;
            this.entryId = entryId;
            this.atMs = atMs;
            this.outcome = outcome;
            this.lapsAfter = lapsAfter;
        }

        ManualTap view() {
            return new ManualTap(id, entryId, atMs, outcome, undone, lapsAfter);
        }
    }

    /**
     * Counts a lap for a car by hand (#956), beside whatever the decoder does. It credits one lap and moves the
     * car's last passing to the tap, so laps and position follow it; its lap time is kept in the lap list but is
     * left out of best, last and average lap, and so is the car's next lap, which starts at the tap. A first tap
     * counts a lap, timed from the race start when it is known.
     *
     * <p>A tap is dropped as a duplicate when it comes less than the duplicate window after the car's last decoder
     * passing or after its last tap, and when the car has already taken the flag. Synchronized, and called on the
     * timing thread so taps and decoder passings are handled one at a time.
     *
     * @param passingTimeMs the tap's UTC time in milliseconds
     * @param nowMs         the server clock, kept for the last lap timeout
     * @param windowEnded   whether the car's time on the track has run out, so this lap is its last
     */
    public synchronized ManualTap applyManualPassing(long entryId, long passingTimeMs, long nowMs, boolean windowEnded) {
        lastPassingNowMs = nowMs;
        LiveRacePosition pos = positions.computeIfAbsent(entryId, id -> {
            LiveRacePosition p = new LiveRacePosition();
            p.setEntryId(id);
            return p;
        });
        // A tap is never earlier than the car's last passing, so its lap time cannot come out negative
        passingTimeMs = Math.max(passingTimeMs, pos.getLastPassingTimeMs());
        long id = manualTaps.size() + 1L;
        if (flagged.contains(entryId)) {
            return addTap(new ManualTapRecord(id, entryId, passingTimeMs, ManualOutcome.ALREADY_FLAGGED,
                    pos.getLapsCompleted()));
        }
        if (manualDuplicateWindowMs > 0
                && (isWithin(pos, passingTimeMs, pos.lastDecoderPassingMs)
                || isWithin(pos, passingTimeMs, pos.lastManualPassingMs))) {
            return addTap(new ManualTapRecord(id, entryId, passingTimeMs, ManualOutcome.DUPLICATE,
                    pos.getLapsCompleted()));
        }
        long prev = pos.getLastPassingTimeMs();
        ManualTapRecord rec = new ManualTapRecord(id, entryId, passingTimeMs, ManualOutcome.COUNTED,
                pos.getLapsCompleted() + 1);
        rec.prevLastPassingMs = prev;
        rec.prevFirstPassingMs = pos.getFirstPassingTimeMs();
        rec.prevLastManualMs = pos.lastManualPassingMs;
        rec.prevAfterManual = pos.afterManual;
        rec.prevFirstFlaggedAtMs = firstFlaggedAtMs;
        rec.prevLastLapCreditedAtMs = lastLapCreditedAtMs;

        if (firstCrossingMs == 0) {
            firstCrossingMs = passingTimeMs;
        }
        long reference = prev > 0 ? prev : startedAtMs;
        long lapMs = reference > 0 ? passingTimeMs - reference : 0;
        if (lapMs > 0) {
            pos.getLapTimes().add(lapMs);
            pos.getManualLapIndexes().add(pos.getLapTimes().size() - 1);
            rec.addedLapTime = true;
        }
        if (prev <= 0) {
            pos.setFirstPassingTimeMs(reference > 0 ? reference : passingTimeMs);
        }
        pos.setLapsCompleted(pos.getLapsCompleted() + 1);
        pos.setLastPassingTimeMs(passingTimeMs);
        pos.lastManualPassingMs = passingTimeMs;
        pos.afterManual = true;
        lastLapCreditedAtMs = nowMs;
        rec.creditedAtMs = nowMs;
        lastCountedAtMs.put(entryId, nowMs);
        if (windowEnded && pos.getLapsCompleted() > 0) {
            flagged.add(entryId);
            rec.setFlag = true;
            if (firstFlaggedAtMs == null) {
                firstFlaggedAtMs = nowMs;
            }
        }
        return addTap(rec);
    }

    private boolean isWithin(LiveRacePosition pos, long tapMs, long earlierMs) {
        return earlierMs > 0 && Math.abs(tapMs - earlierMs) < duplicateWindowMs(pos);
    }

    /**
     * How close a hand tap and a decoder crossing of the same car must be to count as one crossing (#1037): the
     * club's setting, or {@value #DUPLICATE_WINDOW_LAP_SHARE} of the median of the car's last five laps when that is
     * longer, so a tap made several seconds early on a slow car is still absorbed and no impossibly short lap is
     * counted. Caller holds the lock. Milliseconds.
     */
    private long duplicateWindowMs(LiveRacePosition pos) {
        List<Long> laps = pos.getLapTimes();
        if (laps.isEmpty()) {
            return manualDuplicateWindowMs;
        }
        List<Long> recent = new ArrayList<>(laps.subList(Math.max(0, laps.size() - 5), laps.size()));
        Collections.sort(recent);
        long median = recent.get(recent.size() / 2);
        return Math.max(manualDuplicateWindowMs, (long) (median * DUPLICATE_WINDOW_LAP_SHARE));
    }

    private ManualTap addTap(ManualTapRecord rec) {
        manualTaps.add(rec);
        return rec.view();
    }

    /** The hand taps made so far, newest last, including dropped and undone ones. */
    public synchronized List<ManualTap> manualTaps() {
        return manualTaps.stream().map(ManualTapRecord::view).toList();
    }

    /**
     * Takes back the latest counted hand tap, so a mis-tapped car loses the lap. Refused (empty) when there is
     * none, when {@code expectedTapId} is given and is not that tap (so a repeated request cannot take back a second lap), when a later passing or tap has moved the car on from it, or when the finish has already been asked for.
     */
    public synchronized Optional<ManualTap> undoLastManual(Long expectedTapId) {
        if (finishRequested) {
            return Optional.empty();
        }
        for (int i = manualTaps.size() - 1; i >= 0; i--) {
            ManualTapRecord rec = manualTaps.get(i);
            if (rec.outcome != ManualOutcome.COUNTED || rec.undone) {
                continue;
            }
            if (expectedTapId != null && expectedTapId != rec.id) {
                return Optional.empty();
            }
            LiveRacePosition pos = positions.get(rec.entryId);
            if (pos == null || pos.getLastPassingTimeMs() != rec.atMs) {
                return Optional.empty();
            }
            pos.setLapsCompleted(Math.max(0, pos.getLapsCompleted() - 1));
            pos.setLastPassingTimeMs(rec.prevLastPassingMs);
            pos.setFirstPassingTimeMs(rec.prevFirstPassingMs);
            pos.lastManualPassingMs = rec.prevLastManualMs;
            pos.afterManual = rec.prevAfterManual;
            if (rec.addedLapTime && !pos.getLapTimes().isEmpty()) {
                int last = pos.getLapTimes().size() - 1;
                pos.getLapTimes().remove(last);
                pos.getManualLapIndexes().remove(last);
            }
            if (rec.setFlag) {
                flagged.remove(rec.entryId);
                firstFlaggedAtMs = rec.prevFirstFlaggedAtMs;
            }
            // Only roll the race-wide stamp back if no later lap has been credited since
            if (java.util.Objects.equals(lastLapCreditedAtMs, rec.creditedAtMs)) {
                lastLapCreditedAtMs = rec.prevLastLapCreditedAtMs;
            }
            rec.undone = true;
            return Optional.of(rec.view());
        }
        return Optional.empty();
    }

    /**
     * Whether every car that has passed the line has taken the flag, so the race is over. False until at least one
     * car has passed. A car that never crossed is not waited for; the last lap timeout covers a car that stops.
     * Returns true once only, so the caller finishes the race once.
     */
    public synchronized boolean takeFinishRequest() {
        if (finishRequested || !allFlagged(lastPassingNowMs)) {
            return false;
        }
        finishRequested = true;
        return true;
    }

    /** Records that the maximum race window ended the race, before the finish is taken (#428). */
    public synchronized void markCutOff() {
        cutOff = true;
    }

    /** Withdraws {@link #markCutOff()} when the finish it was for did not happen. */
    public synchronized void clearCutOff() {
        cutOff = false;
    }

    /** Whether the maximum race window ended the race: a car with laps that never took the flag did not finish. */
    public synchronized boolean isCutOff() {
        return cutOff;
    }

    /** Server time, in epoch milliseconds, when the first car took the flag, if one has. */
    public synchronized Optional<Long> firstFlaggedAtMs() {
        return Optional.ofNullable(firstFlaggedAtMs);
    }

    /** The laps the car is credited with, 0 if it has not crossed the line. */
    public synchronized int lapsCompleted(long entryId) {
        LiveRacePosition pos = positions.get(entryId);
        return pos == null ? 0 : pos.getLapsCompleted();
    }

    /**
     * How many of its own average laps a car may go without a counted lap before it is judged stopped (a car that
     * broke down or left the track). A stopped car is not waited for when the race ends, and is a DNF in the result.
     * 0 turns the check off.
     */
    public void setStalledAfterLaps(int laps) {
        this.stalledAfterLaps = Math.max(0, laps);
    }

    /** The race was stopped: the cars are judged as of now until it resumes, so a pause is not held against them. */
    public synchronized void pauseStallClocks(long nowMs) {
        if (pausedAtMs == null) {
            pausedAtMs = nowMs;
        }
    }

    /** The race resumed: every car's last counted lap moves on by the length of the pause. Does nothing if not paused. */
    public synchronized void restartStallClocks(long nowMs) {
        if (pausedAtMs != null) {
            pauses.add(new long[] {pausedAtMs, nowMs});
            long pauseMs = Math.max(0, nowMs - pausedAtMs);
            lastCountedAtMs.replaceAll((id, at) -> at + pauseMs);
            pausedAtMs = null;
        }
    }

    /**
     * Whether the car has stopped: it has crossed the line, has not taken the flag, and no lap has counted for
     * {@code stalledAfterLaps} times its average lap. A car with no lap yet is judged by the average of the cars that
     * have one; with none to go by, it is not judged. Never sooner than {@link #MIN_STALLED_MS}. Takes the lock.
     */
    public synchronized boolean isStalled(long entryId, long nowMs) {
        int laps = stalledAfterLaps;
        if (pausedAtMs != null) {
            nowMs = Math.min(nowMs, pausedAtMs);
        }
        Long lastAt = lastCountedAtMs.get(entryId);
        if (laps <= 0 || lastAt == null || flagged.contains(entryId)) {
            return false;
        }
        LiveRacePosition pos = positions.get(entryId);
        Long avgMs = pos == null ? null : pos.getAvgLapMs();
        if (avgMs == null) {
            double sum = 0;
            int n = 0;
            for (LiveRacePosition other : positions.values()) {
                if (other.getAvgLapMs() != null) {
                    sum += other.getAvgLapMs();
                    n++;
                }
            }
            avgMs = n == 0 ? null : (long) (sum / n);
        }
        // A floor, so a tight track or a first short lap cannot make the wait shorter than a marshal needs
        return avgMs != null && avgMs > 0 && nowMs - lastAt > Math.max(laps * avgMs, MIN_STALLED_MS);
    }

    /**
     * Whether the car is a DNF in the result: the maximum race window cut the race off before it took the flag, or
     * the race has reached its end (a car has taken the flag) and this car had stopped.
     */
    public synchronized boolean isDnf(long entryId, long nowMs) {
        return cutOff || (firstFlaggedAtMs != null && isStalled(entryId, nowMs));
    }

    /**
     * Sets whether the entry is out of the race (marked as not started, or withdrawn). The end of the race does not
     * wait for such a car, even if it crossed the line once. Called as the state is made and when an official marks
     * or takes back a DNS; never touches the car's laps or its result row.
     */
    public synchronized void setNotRacing(long entryId, boolean out) {
        if (out) {
            notRacing.add(entryId);
        } else {
            notRacing.remove(entryId);
        }
    }

    /** {@link #allFlagged(long)} at the server's current time. */
    public synchronized boolean allFlagged() {
        return allFlagged(System.currentTimeMillis());
    }

    /**
     * Whether every car that has passed the line has taken the flag or stopped (see {@link #isStalled}), and at least
     * one has taken the flag, so the race is over. A car that never crossed is not waited for, nor is one that is
     * out of the race ({@link #setNotRacing}).
     */
    public synchronized boolean allFlagged(long nowMs) {
        boolean any = false;
        for (LiveRacePosition pos : positions.values()) {
            if (pos.getLastPassingTimeMs() == 0 || notRacing.contains(pos.getEntryId())) {
                continue;
            }
            if (flagged.contains(pos.getEntryId())) {
                any = true;
            } else if (!isStalled(pos.getEntryId(), nowMs)) {
                return false;
            }
        }
        return any;
    }

    /**
     * Decoder time (UTC milliseconds) of the first passing from an entry in the race, which is when a rolling start's
     * clock starts; 0 when no car has crossed.
     */
    public synchronized long firstCrossingMs() {
        return firstCrossingMs;
    }

    /** Server time of the last passing that counted a lap, or empty if none has yet. */
    public synchronized Optional<Long> lastLapCreditedAtMs() {
        return Optional.ofNullable(lastLapCreditedAtMs);
    }

    /**
     * Apply a marshal lap delta (±1). Synchronized.
     *
     * <p>It moves {@code lapsCompleted}, the laps the car is credited with, and never
     * {@code LiveRacePosition.lapCount}, which counts the laps that were actually timed and divides the
     * average lap time. An entry with no passings yet gets a position so a +1 can be given before its first
     * lap; a −1 never takes it below zero.
     */
    public synchronized void applyLapDelta(long entryId, int lapDelta) {
        LiveRacePosition pos = positions.computeIfAbsent(entryId, id -> {
            LiveRacePosition p = new LiveRacePosition();
            p.setEntryId(id);
            return p;
        });
        pos.setLapsCompleted(Math.max(0, pos.getLapsCompleted() + lapDelta));
        adjustedLaps.add(entryId);
    }

    /** Laps the entry has completed in live timing, zero for a car with no passings yet. Synchronized. */
    public synchronized int lapsOf(long entryId) {
        LiveRacePosition pos = positions.get(entryId);
        return pos == null ? 0 : pos.getLapsCompleted();
    }

    /**
     * Adds a referee's time penalty to an entry's time, so the live order and gaps match the result the race will be
     * given. Penalties add up. Synchronized.
     *
     * @param penaltyMs milliseconds to add to the entry's total time; zero or less is ignored
     */
    public synchronized void applyTimePenalty(long entryId, long penaltyMs) {
        if (penaltyMs > 0) {
            timePenaltyMs.merge(entryId, penaltyMs, Long::sum);
        }
    }

    /** The entry's last passing time with its time penalties added, which is what it is ranked and gapped by. */
    private long rankedPassingMs(LiveRacePosition pos, boolean withPenalties) {
        long last = pos.getLastPassingTimeMs();
        // A car that has not crossed has no time to add to
        return withPenalties && last > 0 ? last + timePenaltyMs.getOrDefault(pos.getEntryId(), 0L) : last;
    }

    /**
     * What a car is ranked and gapped by: its last passing with penalties, less its own first counted crossing in a
     * stagger start, so each car is judged over its own window and not penalised for leaving later. In any other
     * start every car shares one start, so it is the passing time as before.
     */
    private long rankedTimeMs(LiveRacePosition pos, boolean withPenalties) {
        long ranked = rankedPassingMs(pos, withPenalties);
        boolean ownWindow = staggered && ranked > 0 && pos.getFirstPassingTimeMs() > 0;
        return ownWindow ? ranked - pos.getFirstPassingTimeMs() : ranked;
    }

    /**
     * Calculate current positions and return a sorted snapshot, with time penalties added to each car's time.
     * Sorted by {@link RaceOrder}: lapsCompleted DESC, then penalised time ASC (earlier finish = better position on
     * same lap, a car with no time behind the others on its laps); in a
     * stagger start that time runs from each car's own first crossing ({@link #rankedTimeMs}).
     * Gap to leader = |leaderTime - myTime| (same-logical-clock approximation), also penalised.
     * Time gaps are only meaningful for cars on the same lap. Cars on fewer laps carry
     * lapsDown > 0; the frontend renders "+N Lap(s)" instead of a time for those rows.
     * A gap is null, not 0, until both cars have a time: in a stagger start a car has none until it has completed a
     * lap, so no gap or battle shows between cars that have only crossed the line once (#1199).
     */
    public synchronized List<LiveTimingRowDto> calculatePositions() {
        return calculatePositions(true);
    }

    /**
     * The positions as timed, with no time penalties: the base the stored result's corrections are applied to
     * ({@code ResultSnapshotService}), so a penalty is added once.
     */
    public synchronized List<LiveTimingRowDto> calculateTimedPositions() {
        return calculatePositions(false);
    }

    private List<LiveTimingRowDto> calculatePositions(boolean withPenalties) {
        List<LiveRacePosition> sorted = positions.values().stream()
                .sorted(RaceOrder.<LiveRacePosition>comparator(LiveRacePosition::getLapsCompleted,
                                pos -> rankedTimeMs(pos, withPenalties))
                        .thenComparingLong(pos -> rankedPassingMs(pos, withPenalties)))
                .toList();

        List<LiveTimingRowDto> result = new ArrayList<>(sorted.size());
        int leaderLaps = sorted.isEmpty() ? 0 : sorted.get(0).getLapsCompleted();
        Long leaderLastPassing = sorted.isEmpty() || !hasTime(sorted.get(0)) ? null
                : rankedTimeMs(sorted.get(0), withPenalties);
        Long prevLastPassing = null;
        int prevLaps = leaderLaps;

        for (int i = 0; i < sorted.size(); i++) {
            LiveRacePosition pos = sorted.get(i);
            int position = i + 1;
            if (sharedPlacesOnTies && i > 0) {
                LiveRacePosition ahead = sorted.get(i - 1);
                // A dead heat (see DeadHeat): the same rule as the stored result's
                if (DeadHeat.shares(ahead.getLapsCompleted(), rankedTimeMs(ahead, withPenalties),
                        pos.getLapsCompleted(), rankedTimeMs(pos, withPenalties))) {
                    position = result.get(i - 1).position();
                }
            }
            int lapsDown = leaderLaps - pos.getLapsCompleted();
            int intervalLapsDown = prevLaps - pos.getLapsCompleted();

            // Time gaps only valid between cars on the same lap; null them when laps differ
            long time = rankedTimeMs(pos, withPenalties);
            Long gapToLeader = (i == 0 || leaderLastPassing == null || !hasTime(pos) || lapsDown > 0) ? null
                    : Math.abs(leaderLastPassing - time);
            Long gapToAhead = (i == 0 || prevLastPassing == null || !hasTime(pos) || intervalLapsDown > 0) ? null
                    : Math.abs(prevLastPassing - time);

            result.add(new LiveTimingRowDto(
                    pos.getEntryId(),
                    entryNames.getOrDefault(pos.getEntryId(), "Entry " + pos.getEntryId()),
                    entryCarNumbers.get(pos.getEntryId()),
                    position,
                    pos.getLapsCompleted(),
                    pos.getLastPassingTimeMs(),
                    pos.getLastLapMs(),
                    pos.getBestLapMs(),
                    pos.getAvgLapMs(),
                    overallBestLapMs,
                    lapsDown,
                    intervalLapsDown,
                    gapToLeader,
                    gapToAhead,
                    totalTimeMs(pos, withPenalties),
                    flagged.contains(pos.getEntryId()),
                    withPenalties ? timePenaltyMs.getOrDefault(pos.getEntryId(), 0L) : 0L,
                    entryStartPositions.get(pos.getEntryId()),
                    RaceHighlights.lastLapFlying(pos.getLapTimes()),
                    null,
                    pos.getManualLapIndexes().contains(pos.getLapTimes().size() - 1)
            ));
            prevLastPassing = hasTime(pos) ? time : null;
            prevLaps = pos.getLapsCompleted();
        }
        return result;
    }

    /**
     * Whether the car has a time to be gapped by: it has crossed the line, and in a stagger start it has also run
     * from that first crossing to a later one. A time penalty alone is not a time (#1199). Caller holds the lock.
     */
    private boolean hasTime(LiveRacePosition pos) {
        long last = pos.getLastPassingTimeMs();
        return staggered ? pos.getFirstPassingTimeMs() > 0 && last > pos.getFirstPassingTimeMs() : last > 0;
    }

    /**
     * Start to the car's last crossing plus its time penalties, as the result keeps it; null before it has crossed
     * or with no known start. In a stagger start the start is the car's own first counted crossing, so it is null
     * until the car has completed a lap.
     */
    private Long totalTimeMs(LiveRacePosition pos, boolean withPenalties) {
        if (staggered) {
            return hasTime(pos) ? rankedTimeMs(pos, withPenalties) : null;
        }
        long start = rollingStart ? firstCrossingMs : startedAtMs;
        return start > 0 && pos.getLastPassingTimeMs() > start
                ? rankedPassingMs(pos, withPenalties) - start : null;
    }

    /**
     * Takes an update of the order into the battle tracker and returns the battles it shows (#505). Called by
     * {@code LapTimingService} for each update it broadcasts, on the timing thread or a request thread.
     *
     * @param rows the order as just broadcast
     */
    public synchronized List<BattleGroupDto> advanceBattles(List<LiveTimingRowDto> rows) {
        battles = battleTracker.advance(rows);
        return battles;
    }

    /** The order and the battles it shows, taken together, and whether the battles differ from the last update. */
    public record TimingSnapshot(List<LiveTimingRowDto> rows, List<BattleGroupDto> battles, boolean battlesChanged) {
    }

    /**
     * Works out the order and takes it into the battle tracker under one lock, so two threads (the timing thread and a
     * request thread giving a penalty) never feed the tracker older rows after newer ones (#505).
     */
    public synchronized TimingSnapshot snapshot() {
        List<LiveTimingRowDto> rows = calculatePositions();
        List<BattleGroupDto> before = battles;
        List<BattleGroupDto> after = advanceBattles(rows);
        return new TimingSnapshot(rows, after, !after.equals(before));
    }

    /** The battles as of the last update, empty before the first. */
    public synchronized List<BattleGroupDto> battles() {
        return battles;
    }

    public List<LapPassingEvent> getLapHistory() {
        return lapHistory;
    }

    /**
     * Retroactively credit all lapHistory entries for an unknown transponder
     * to the now-identified entry. Removes the transponder from the unknown set and recalculates
     * positions. Idempotent — if the transponder is already linked to the same entry, returns
     * current positions without replaying history (prevents lap doubling on re-submit).
     *
     * <p>Uses {@link #applyPositionUpdate} (not {@link #applyLapPassing}) to avoid
     * re-adding events to lapHistory during iteration, which would cause
     * ConcurrentModificationException and duplicate history entries.
     *
     * <p>It assumes the target entry has no passings of its own: the replayed laps are credited on top of
     * whatever it already has, and lap times are worked out from the replay's own order, so linking a
     * transponder to an entry that is already being timed on another number double-counts.
     * {@code TransponderLinkService} refuses that (see {@link #isBeingTimed}), but checks before its transaction
     * commits, so an entry whose first passing lands in between is not caught.
     *
     * @return recalculated position list; empty list if no matching lapHistory entries.
     */
    public synchronized List<LiveTimingRowDto> retroactiveLinkTransponder(
            String transponderNumber, long entryId) {
        return retroactiveLinkTransponder(transponderNumber, entryId, ReplayRules.NONE);
    }

    /**
     * As {@link #retroactiveLinkTransponder(String, long)}, for a race with a length: the replay ends the car's
     * race where it would have ended had the number been known, so a link made late does not credit the passings
     * after the car's time ran out (the lap that counted after it is the last, as for any car). A race of a set
     * number of laps ends at the lap that makes the target. The time is judged from the race start and the car's
     * start offset, and takes off the stops the state has seen (see {@link #raceElapsedAt}).
     *
     * <p>In a stagger start the replay also settles the car's own start from its first crossing at or after its
     * slot, as a live crossing does. Without that the first live crossing after the link settled it, so the car's
     * window began at the link and it kept racing for a whole race length after it.
     *
     * @param rules what ends a car's race and how late its start may slip, as a live crossing is judged
     */
    public synchronized List<LiveTimingRowDto> retroactiveLinkTransponder(
            String transponderNumber, long entryId, ReplayRules rules) {
        // Idempotency guard: if already linked to this entry, skip replay to prevent double-counting
        Long existingLink = runtimeLinks.get(transponderNumber);
        if (existingLink != null && existingLink.equals(entryId)) {
            return calculatePositions();
        }
        for (LapPassingEvent event : lapHistory) {
            if (transponderNumber.equals(event.transponderNumber())) {
                replayPassing(event, entryId, rules);
            }
        }
        runtimeLinks.put(transponderNumber, entryId);
        seenUnknownTransponders.remove(transponderNumber);
        return calculatePositions();
    }

    /**
     * Why a number linked in this race cannot be moved to another entry or unlinked, or null when it can (#1034).
     * It can be moved only when the entry it was linked to has laps from that number alone: laps from another
     * number of theirs, or counted by hand, cannot be told apart from it, so the referee adjusts those instead.
     *
     * @param newEntryId the entry to move it to, or null to unlink it
     */
    public synchronized String relinkRefusal(String transponderNumber, Long newEntryId) {
        Long from = runtimeLinks.get(transponderNumber);
        if (from == null) {
            return "Transponder " + transponderNumber + " has not been linked in this race";
        }
        if (from.equals(newEntryId)) {
            return "Transponder " + transponderNumber + " is already linked to that entry";
        }
        if (adjustedLaps.contains(from) || flagged.contains(from)) {
            return LAPS_CANT_BE_SEPARATED;
        }
        Set<String> numbers = creditedNumbers.getOrDefault(from, Set.of());
        LiveRacePosition pos = positions.get(from);
        if (numbers.stream().anyMatch(n -> !n.equals(transponderNumber))
                || (pos != null && (pos.lastManualPassingMs > 0 || !pos.getManualLapIndexes().isEmpty()))) {
            return LAPS_CANT_BE_SEPARATED;
        }
        if (newEntryId != null && isBeingTimed(newEntryId)) {
            return "The other driver is already being timed in this race, so the number can't be added to them";
        }
        return null;
    }

    /**
     * Moves a linked number's passings from the entry it was linked to onto another entry, or, with a null target,
     * back to unknown (#1034). The old entry loses the laps and the target gets them replayed from the history.
     * Check {@link #relinkRefusal} first; this does not. Recalculates the race's best lap from what is left.
     *
     * @return the new running order
     */
    public synchronized List<LiveTimingRowDto> relinkTransponder(String transponderNumber, Long newEntryId) {
        return relinkTransponder(transponderNumber, newEntryId, ReplayRules.NONE);
    }

    /** As {@link #relinkTransponder(String, Long)}, judging the replayed crossings by the race's rules (see {@link ReplayRules}). */
    public synchronized List<LiveTimingRowDto> relinkTransponder(String transponderNumber, Long newEntryId,
                                                                 ReplayRules rules) {
        // The caller checked before its transaction committed; a crossing may have changed things since
        if (relinkRefusal(transponderNumber, newEntryId) != null) {
            return calculatePositions();
        }
        Long from = runtimeLinks.get(transponderNumber);
        if (from != null) {
            positions.remove(from);
            flagged.remove(from);
            lastCountedAtMs.remove(from);
            creditedNumbers.remove(from);
            resetStart(from);
        }
        if (newEntryId == null) {
            runtimeLinks.remove(transponderNumber);
            seenUnknownTransponders.add(transponderNumber);
        } else {
            resetStart(newEntryId);
            for (LapPassingEvent event : lapHistory) {
                if (transponderNumber.equals(event.transponderNumber())) {
                    replayPassing(event, newEntryId, rules);
                }
            }
            runtimeLinks.put(transponderNumber, newEntryId);
        }
        overallBestLapMs = positions.values().stream().map(LiveRacePosition::getBestLapMs)
                .filter(Objects::nonNull).min(Long::compare).orElse(null);
        return calculatePositions();
    }

    private static final String LAPS_CANT_BE_SEPARATED = "A driver has laps from more than one transponder, counted by"
            + " hand or adjusted by a marshal, or has taken the flag, so their laps can't be moved. Adjust their"
            + " laps with a marshal lap instead";

    /** The numbers linked in this race and who they are linked to, by number (#1034). */
    public synchronized List<LinkedTransponderDto> linkedTransponders() {
        return runtimeLinks.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(link -> {
                    LiveRacePosition pos = positions.get(link.getValue());
                    return new LinkedTransponderDto(link.getKey(), link.getValue(),
                            entryNames.get(link.getValue()), entryCarNumbers.get(link.getValue()),
                            pos == null ? 0 : pos.getLapsCompleted());
                }).toList();
    }

    /** The one transponder number that has credited this entry, or null. For the audit row of a swap. */
    public synchronized String numberOf(long entryId) {
        return soleNumber(entryId);
    }

    /** The one transponder number that has credited this entry, or null when it has none or more than one. */
    private String soleNumber(long entryId) {
        Set<String> numbers = creditedNumbers.getOrDefault(entryId, Set.of());
        return numbers.size() == 1 ? numbers.iterator().next() : null;
    }

    /**
     * Why two drivers' transponders can't be swapped, or null when they can (#1034). Each driver must have crossed
     * the line on exactly one number and have no laps counted by hand, so each one's laps are the other's to take.
     */
    public synchronized String swapRefusal(long entryA, long entryB) {
        if (entryA == entryB) {
            return "Pick two different drivers";
        }
        for (long entryId : new long[] {entryA, entryB}) {
            LiveRacePosition pos = positions.get(entryId);
            if (pos == null || pos.getLastPassingTimeMs() <= 0) {
                return "Both drivers must have crossed the line. For a driver who hasn't, move the number with Change instead";
            }
            if (soleNumber(entryId) == null || pos.lastManualPassingMs > 0 || !pos.getManualLapIndexes().isEmpty()
                    || adjustedLaps.contains(entryId) || flagged.contains(entryId)) {
                return LAPS_CANT_BE_SEPARATED;
            }
        }
        return null;
    }

    /**
     * Gives each of two drivers the laps the other's transponder made, for two cars that carried each other's
     * numbers (#1034). Both are rebuilt from the passings in the history, and each number is linked to the other
     * driver so later crossings follow. Check {@link #swapRefusal} first; this does not.
     *
     * @return the new running order
     */
    public synchronized List<LiveTimingRowDto> swapTransponders(long entryA, long entryB) {
        return swapTransponders(entryA, entryB, ReplayRules.NONE);
    }

    /** As {@link #swapTransponders(long, long)}, judging the replayed crossings by the race's rules (see {@link ReplayRules}). */
    public synchronized List<LiveTimingRowDto> swapTransponders(long entryA, long entryB, ReplayRules rules) {
        if (swapRefusal(entryA, entryB) != null) {
            return calculatePositions();
        }
        String numberA = soleNumber(entryA);
        String numberB = soleNumber(entryB);
        for (long entryId : new long[] {entryA, entryB}) {
            positions.remove(entryId);
            flagged.remove(entryId);
            lastCountedAtMs.remove(entryId);
            creditedNumbers.remove(entryId);
            resetStart(entryId);
        }
        runtimeLinks.put(numberA, entryB);
        runtimeLinks.put(numberB, entryA);
        for (LapPassingEvent event : lapHistory) {
            if (numberA.equals(event.transponderNumber())) {
                replayPassing(event, entryB, rules);
            } else if (numberB.equals(event.transponderNumber())) {
                replayPassing(event, entryA, rules);
            }
        }
        overallBestLapMs = positions.values().stream().map(LiveRacePosition::getBestLapMs)
                .filter(Objects::nonNull).min(Long::compare).orElse(null);
        return calculatePositions();
    }

    /**
     * Counts lapHistory entries for a given transponder number.
     * Used by TransponderLinkService to report lapsCredited before linking.
     */
    public synchronized int countPassingsForTransponder(String transponderNumber) {
        return passingCounts.getOrDefault(transponderNumber, 0);
    }

    /**
     * What a replay of earlier crossings needs to judge them as a live crossing is judged: the race length or lap
     * target that ends a car's race, and in a stagger start the most a car's start may slip past its slot.
     *
     * @param durationMs the race length in milliseconds, or null for none
     * @param lapTarget  the laps a race is run to, or null for none
     * @param maxLateMs  the most a car's start may slip past its slot, or null for no limit
     */
    public record ReplayRules(Long durationMs, Integer lapTarget, Long maxLateMs) {
        /** No length, no target and no limit: a replay that never flags a car. */
        public static final ReplayRules NONE = new ReplayRules(null, null, null);
    }

    /**
     * The race clock at a past instant, in milliseconds: the time since the start less the stops, as the clock
     * itself counts. A stop before this state was made is not known, so a replay of an older passing may read late.
     */
    private long raceElapsedAt(long atMs) {
        // A rolling start's clock begins at the first car's crossing, not at the start command
        long base = rollingStart && firstCrossingMs > 0 ? firstCrossingMs : startedAtMs;
        long elapsed = atMs - base;
        for (long[] pause : pauses) {
            elapsed -= Math.max(0, Math.min(pause[1], atMs) - Math.max(pause[0], base));
        }
        if (pausedAtMs != null) {
            elapsed -= Math.max(0, atMs - Math.max(pausedAtMs, base));
        }
        return elapsed;
    }

    /**
     * Puts a car's start back to its slot, before its crossings are replayed for a relink or a swap, so the replay
     * settles it again from the first crossing of the number it now has.
     */
    private void resetStart(long entryId) {
        crossedStart.remove(entryId);
        // The replay finds the jump starts again from the crossings the entry now has
        jumpStartEarlyMs.remove(entryId);
        jumpStartDismissed.remove(entryId);
        Long slot = slotMs.get(entryId);
        if (slot != null) {
            startOffsetMs.put(entryId, slot);
        }
    }

    /**
     * Replays one passing of a number that now belongs to {@code entryId} (a link, relink or swap), judging it as a
     * live crossing is judged, against this entry's own slot. A crossing that was left out live for the number's
     * earlier owner as a jump start is counted if it is on time for this entry, and a counted one that is early for
     * this entry is left out and marked ignored. A car that has taken the flag counts no more laps, and the passing
     * that counts a lap once its time has run out is its last. Jump starts the replay finds are noted but not
     * announced; {@code LapTimingService} sends the referee the new list afterwards.
     */
    private void replayPassing(LapPassingEvent event, Long entryId, ReplayRules rules) {
        if (flagged.contains(entryId)) {
            return;
        }
        if (!(staggered && startedAtMs > 0) && ignoredPassings.contains(event)) {
            return; // left out live as a jump start, and the start is not known to judge it again
        }
        if (staggered && startedAtMs > 0) {
            long elapsedMs = raceElapsedAt(event.rtcTimeMicros() / 1000L);
            long earlyMs = earlyByMs(entryId, elapsedMs);
            if (earlyMs > LapTimingService.JUMP_START_GRACE_MS && !crossedStart.contains(entryId)) {
                // Noted as a live crossing is, whatever the rule does with it: the referee sees it, KEEP_SLOT_WINDOW needs it
                jumpStartEarlyMs.putIfAbsent(entryId, earlyMs);
            }
            if (isBeforeSlot(entryId, elapsedMs)) {
                // a jump start crossing is kept in the history but not counted
                ignoredPassings.add(event);
                return;
            }
            onStaggerCrossing(entryId, elapsedMs, rules.maxLateMs());
        }
        applyPositionUpdate(event, entryId);
        LiveRacePosition pos = positions.get(entryId);
        if (pos != null && pos.getLastPassingTimeMs() == event.rtcTimeMicros() / 1000L) {
            // A crossing left out for the driver who held the number may be on time for the one who has it now
            ignoredPassings.remove(event);
        }
        if (pos == null || pos.getLapsCompleted() <= 0 || pos.getLastPassingTimeMs() != event.rtcTimeMicros() / 1000L) {
            return; // the passing did not count a lap
        }
        boolean ended;
        if (rules.lapTarget() != null) {
            ended = pos.getLapsCompleted() >= rules.lapTarget();
        } else {
            ended = rules.durationMs() != null && startedAtMs > 0
                    && raceElapsedAt(event.rtcTimeMicros() / 1000L) >= rules.durationMs() + startOffsetMs(entryId);
        }
        if (ended) {
            flagged.add(entryId);
            if (firstFlaggedAtMs == null) {
                firstFlaggedAtMs = lastPassingNowMs;
            }
        }
    }

    /**
     * Updates the in-memory position state for a passing event WITHOUT adding to lapHistory.
     * Used by retroactiveLinkTransponder to replay historical events for a newly-linked entry.
     */
    private void applyPositionUpdate(LapPassingEvent event, Long entryId) {
        long passingTimeMs = event.rtcTimeMicros() / 1000L;
        if (entryId == null) {
            return;
        }
        LiveRacePosition pos = positions.computeIfAbsent(entryId, id -> {
            LiveRacePosition p = new LiveRacePosition();
            p.setEntryId(id);
            return p;
        });
        creditedNumbers.computeIfAbsent(entryId, id -> new HashSet<>()).add(event.transponderNumber());
        if (creditLap(pos, passingTimeMs)) {
            // Judged for a stop from the latest passing handled, so a linked car that then breaks down is not waited
            // for until the timeout: it has no counted lap of its own on this clock, and would never be stalled
            lastCountedAtMs.putIfAbsent(entryId, lastPassingNowMs);
        }
    }

    /**
     * Records a passing for a position. A car's first passing after the start is not a lap: it only
     * starts the timing of the first lap. Every later passing counts one more lap and works out its lap
     * time from the previous passing: last, best and average lap, and the race's overall best. A gap of 0
     * or less (a repeat or out-of-order passing) still counts the lap but gives no lap time, unless the
     * entry has a minimum lap: then it is ignored.
     *
     * <p>A passing sooner after the car's last counted one than its minimum lap (TRACK-02) is ignored: a double
     * read of the loop or a cut. It leaves the car's last passing alone, so the next real crossing is timed from
     * the last lap that counted. A car's first passing has no lap to measure and is never ignored. Returns whether
     * the passing counted.
     */
    private boolean creditLap(LiveRacePosition pos, long passingTimeMs) {
        long prevPassingTime = pos.getLastPassingTimeMs();
        Long minimum = minLapMs.get(pos.getEntryId());
        if (minimum != null && prevPassingTime > 0 && passingTimeMs - prevPassingTime < minimum) {
            return false;
        }
        pos.setLastPassingTimeMs(passingTimeMs);
        if (prevPassingTime <= 0) {
            pos.setFirstPassingTimeMs(passingTimeMs);
        } else {
            pos.setLapsCompleted(pos.getLapsCompleted() + 1);
            long lapMs = passingTimeMs - prevPassingTime;
            if (lapMs > 0 && pos.afterManual) {
                // This lap starts at a hand tap, so it is not timed well enough for best or average lap
                pos.getLapTimes().add(lapMs);
                pos.getManualLapIndexes().add(pos.getLapTimes().size() - 1);
            } else if (lapMs > 0) {
                pos.setLastLapMs(lapMs);
                pos.accumulateLap(lapMs);
                pos.getLapTimes().add(lapMs);
                Long currentBest = pos.getBestLapMs();
                if (currentBest == null || lapMs < currentBest) {
                    pos.setBestLapMs(lapMs);
                }
                if (overallBestLapMs == null || lapMs < overallBestLapMs) {
                    overallBestLapMs = lapMs;
                }
            }
            pos.afterManual = false;
            pos.lastManualPassingMs = 0;
        }
        return true;
    }

    /**
     * Returns a single entry's live position for ResultSnapshotService. It is the live object, not a copy:
     * safe only because it is called once the race is FINISHED and no more passings change it.
     */
    public synchronized LiveRacePosition getPositionSnapshot(long entryId) {
        return positions.get(entryId);
    }

    /**
     * A copy of one entry's lap durations (milliseconds, in the order the laps were counted), taken under the lock so
     * it is consistent with a concurrent passing. Empty when the entry has none.
     */
    public synchronized List<Long> lapTimesSnapshot(long entryId) {
        LiveRacePosition pos = positions.get(entryId);
        return pos == null || pos.getLapTimes() == null ? List.of() : List.copyOf(pos.getLapTimes());
    }

    /**
     * The running order and the place each car held at the end of every lap so far. The rows and every car's lap
     * times are copied together under the lock, so a passing arriving meanwhile can't leave a car's lap times and lap
     * count out of step; the ordering itself is worked out after the lock is released, so the timing thread isn't
     * held up. Called per request from the boards' position chart, on a Tomcat thread.
     */
    public LapOrder lapOrder() {
        List<LiveTimingRowDto> rows;
        Map<Long, List<Long>> lapTimes = new HashMap<>();
        synchronized (this) {
            rows = calculatePositions();
            for (LiveTimingRowDto row : rows) {
                lapTimes.put(row.entryId(), lapTimesSnapshot(row.entryId()));
            }
        }
        return LapOrder.of(rows, lapTimes, staggered);
    }
}
