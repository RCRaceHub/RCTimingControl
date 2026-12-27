package dev.monkeypatch.rctiming.practice;

import dev.monkeypatch.rctiming.practice.dto.PracticeTimingRowDto;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

/**
 * In-memory practice session timing state.
 * One instance per active practice session, held in PracticeTimingService.
 * Thread-safe via ConcurrentHashMap and synchronized compute operations.
 *
 * Also holds what the service needs between passings of one session: each transponder's previous passing
 * time and the number of laps already saved, so a passing needs no query to work out its lap time or number.
 *
 * Sorted by: laps desc, then best lap asc (consistent with live race display).
 * Best-N consecutive laps uses O(n) sliding window algorithm, and only within one run (#151): a run ends when a
 * transponder is quiet for longer than the session's pause, and the pause is never counted as a lap.
 */
public class LivePracticeState {

    /** How long a transponder may be quiet before its next passing starts a new run, unless the session says. */
    static final long DEFAULT_PAUSE_SECONDS = 180;

    /**
     * A passing's lap time, null when it only starts a run, and the run it belongs to. {@code ignoredAfterMs} is set
     * instead when the passing is left out as too short (#1193): the milliseconds since the last counted one.
     */
    public record Passing(Long lapTimeMs, int runNumber, Long ignoredAfterMs) {
        public Passing(Long lapTimeMs, int runNumber) {
            this(lapTimeMs, runNumber, null);
        }
    }

    private final int bestLapN;
    private final long pauseMicros;
    private final Map<String, Integer> runNumbers = new ConcurrentHashMap<>();
    private final Map<String, ParticipantState> participants = new ConcurrentHashMap<>();
    /** Transponders already matched against history and the entry list. */
    private final Set<String> matched = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> lastRtcMicros = new ConcurrentHashMap<>();
    /** The highest lap number given to each transponder so far. */
    private final Map<String, Integer> savedLaps = new ConcurrentHashMap<>();

    /** A state with the default pause between runs. {@code bestLapN} is how many consecutive laps the best-N column sums. */
    public LivePracticeState(int bestLapN) {
        this(bestLapN, DEFAULT_PAUSE_SECONDS);
    }

    /** As {@link #LivePracticeState(int)}, with the session's own pause (in seconds) that ends a run. */
    public LivePracticeState(int bestLapN, long pauseSeconds) {
        this.bestLapN = bestLapN;
        this.pauseMicros = pauseSeconds * 1_000_000L;
    }

    /**
     * Notes a passing and returns the lap time since the transponder's previous one, in milliseconds, and its run.
     * The lap time is null for its first passing, for one that is not later than the last (a lap needs a positive
     * time), and for the first passing after a pause longer than the session's: that one starts the next run.
     */
    public Passing notePassing(String transponderNumber, long rtcTimeMicros) {
        return notePassing(transponderNumber, rtcTimeMicros, () -> 0);
    }

    /**
     * As {@link #notePassing(String, long)}. {@code highestSavedRun} is asked once per transponder, for its first
     * passing in this state, so after a restart in the middle of a session the first passing starts the run after
     * the last one saved: how long the transponder was quiet is not known, so it is not joined to that run.
     */
    public Passing notePassing(String transponderNumber, long rtcTimeMicros, IntSupplier highestSavedRun) {
        return notePassing(transponderNumber, rtcTimeMicros, highestSavedRun, 0);
    }

    /**
     * As {@link #notePassing(String, long, IntSupplier)}, leaving out a passing sooner than {@code minimumMs} after the
     * transponder's last counted one; 0 leaves none out. An ignored passing does not move the last one, so the next
     * real crossing is timed from the last lap that counted, as in a race.
     */
    public Passing notePassing(String transponderNumber, long rtcTimeMicros, IntSupplier highestSavedRun,
                               long minimumMs) {
        Long last = lastRtcMicros.get(transponderNumber);
        if (last != null && minimumMs > 0 && rtcTimeMicros >= last
                && rtcTimeMicros - last < minimumMs * 1000L) {
            return new Passing(null, runNumbers.getOrDefault(transponderNumber, 1), (rtcTimeMicros - last) / 1000L);
        }
        Long previous = lastRtcMicros.put(transponderNumber, rtcTimeMicros);
        if (previous == null) {
            int run = highestSavedRun.getAsInt() + 1;
            runNumbers.put(transponderNumber, run);
            return new Passing(null, run);
        }
        long deltaMicros = rtcTimeMicros - previous;
        if (deltaMicros > pauseMicros) {
            return new Passing(null, runNumbers.merge(transponderNumber, 1, Integer::sum));
        }
        int run = runNumbers.getOrDefault(transponderNumber, 1);
        long deltaMs = deltaMicros / 1000L;
        return new Passing(deltaMs > 0 ? deltaMs : null, run);
    }

    /**
     * The number for the transponder's next saved lap. {@code alreadySaved} is asked once per
     * transponder, the first time, so laps saved before this state was built (a restart in the middle of
     * a session) are not numbered again.
     */
    public int nextLapNumber(String transponderNumber, IntSupplier alreadySaved) {
        return savedLaps.compute(transponderNumber,
                (t, saved) -> (saved == null ? alreadySaved.getAsInt() : saved) + 1);
    }

    /**
     * Record a lap passing for a transponder.
     * If lapTimeMs is null (first crossing), the participant is noted with no lap.
     */
    public void recordLap(String transponderNumber, Long userId, String racerName, Long lapTimeMs) {
        recordLap(transponderNumber, userId, racerName, lapTimeMs, 1);
    }

    /** As {@link #recordLap(String, Long, String, Long)}, for a lap in the given run. */
    public void recordLap(String transponderNumber, Long userId, String racerName, Long lapTimeMs, int runNumber) {
        participants.compute(transponderNumber, (k, state) -> {
            if (state == null) {
                state = new ParticipantState(transponderNumber, userId, racerName);
            }
            // Update the name if we just resolved an unknown transponder
            if (racerName != null && state.racerName == null) {
                state.userId = userId;
                state.racerName = racerName;
            }
            state.addLap(lapTimeMs, runNumber);
            return state;
        });
    }

    /** Every transponder that has passed in the session. */
    public Set<String> getAllTransponders() {
        return new HashSet<>(participants.keySet());
    }

    /** The name the transponder already shows, or null when it has none yet. */
    public String knownName(String transponderNumber) {
        ParticipantState state = participants.get(transponderNumber);
        return state == null ? null : state.racerName;
    }

    /**
     * Link an unknown transponder to a user (retroactive/on-the-fly linking). Does nothing for a transponder that
     * has not passed in this session. Laps already recorded stay with the transponder and show under the new name.
     */
    public void linkTransponder(String transponderNumber, Long userId, String racerName) {
        ParticipantState state = participants.get(transponderNumber);
        if (state != null) {
            state.userId = userId;
            state.racerName = racerName;
        }
    }

    /**
     * Whether this is the first time the transponder is being matched since the last {@link #forgetMatches()}. The
     * caller matches a car once, not on every passing.
     */
    public boolean firstMatch(String transponderNumber) {
        return matched.add(transponderNumber);
    }

    /** Lets every car be matched again, as after the session's event changes. */
    public void forgetMatches() {
        matched.clear();
    }

    /**
     * Records what the transponder match found for a car that has passed: where a name came from, how many drivers
     * could own it, and whether it is off the event's entry list. Does nothing for a car not in the session.
     */
    public void annotate(String transponderNumber, String matchNote, int suggestionCount, boolean notEntered) {
        ParticipantState state = participants.get(transponderNumber);
        if (state != null) {
            state.matchNote = matchNote;
            state.suggestionCount = suggestionCount;
            state.notEntered = notEntered;
        }
    }

    /**
     * Calculate positions and return timing rows.
     * Sorted by: laps desc (more laps = better), then best lap asc (lower = better).
     */
    public List<PracticeTimingRowDto> calculatePositions() {
        List<ParticipantState> sorted = new ArrayList<>(participants.values());
        sorted.sort((a, b) -> {
            // Lap count comparison (higher is better)
            int lapCompare = Integer.compare(b.getLapCount(), a.getLapCount());
            if (lapCompare != 0) return lapCompare;
            // Best lap comparison (lower is better), null-safe
            Long aBest = a.getBestLap();
            Long bBest = b.getBestLap();
            if (aBest == null && bBest == null) return 0;
            if (aBest == null) return 1;
            if (bBest == null) return -1;
            return Long.compare(aBest, bBest);
        });

        List<PracticeTimingRowDto> rows = new ArrayList<>();
        int pos = 1;
        for (ParticipantState p : sorted) {
            rows.add(new PracticeTimingRowDto(
                    pos++,
                    p.transponderNumber,
                    p.userId,
                    p.racerName != null ? p.racerName : "Unknown #" + p.transponderNumber,
                    p.getLapCount(),
                    p.getBestLap(),
                    p.getBestConsecutiveN(bestLapN),
                    p.getLastLap(),
                    p.runs,
                    p.racerName == null,
                    p.matchNote,
                    p.suggestionCount,
                    p.notEntered
            ));
        }
        return rows;
    }

    /**
     * Returns transponder numbers that have no name yet (no matching entry and not linked).
     */
    public Set<String> getUnknownTransponders() {
        Set<String> unknown = new HashSet<>();
        for (ParticipantState p : participants.values()) {
            if (p.racerName == null) {
                unknown.add(p.transponderNumber);
            }
        }
        return unknown;
    }

    /**
     * One transponder's laps in the session. Not synchronized itself: it is changed only inside
     * {@code participants.compute}, which locks the transponder's entry, and read when positions are worked out.
     */
    static class ParticipantState {
        String transponderNumber;
        Long userId;
        String racerName;
        /** Where a name chosen from history came from, or null. Set by the transponder match (#1177). */
        String matchNote;
        /** How many drivers could own this unknown car's number, 0 if none or one. */
        int suggestionCount;
        /** Off the entry list of the session's event. */
        boolean notEntered;
        /** Only lap times with non-null lapTimeMs (real completed laps). */
        final List<Long> lapTimes = new ArrayList<>();
        /** The run of each lap in {@code lapTimes}, in step with it. */
        final List<Integer> lapRuns = new ArrayList<>();
        /** The highest run seen, which counts a run whose first passing has no lap yet. */
        int runs = 1;

        ParticipantState(String transponderNumber, Long userId, String racerName) {
            this.transponderNumber = transponderNumber;
            this.userId = userId;
            this.racerName = racerName;
        }

        void addLap(Long lapTimeMs, int runNumber) {
            runs = Math.max(runs, runNumber);
            if (lapTimeMs != null && lapTimeMs > 0) {
                lapTimes.add(lapTimeMs);
                lapRuns.add(runNumber);
            }
        }

        int getLapCount() {
            return lapTimes.size();
        }

        Long getBestLap() {
            return lapTimes.stream().min(Long::compareTo).orElse(null);
        }

        Long getLastLap() {
            return lapTimes.isEmpty() ? null : lapTimes.get(lapTimes.size() - 1);
        }

        /**
         * Sliding window: find minimum sum of N consecutive lap times, within one run.
         * O(n) algorithm per run: initialise first window, slide right.
         * Returns null if no run has N completed laps.
         */
        Long getBestConsecutiveN(int n) {
            Long best = null;
            int start = 0;
            while (start < lapTimes.size()) {
                int end = start;
                while (end < lapTimes.size() && lapRuns.get(end).equals(lapRuns.get(start))) {
                    end++;
                }
                best = smaller(best, bestWindow(start, end, n));
                start = end;
            }
            return best;
        }

        private Long bestWindow(int from, int to, int n) {
            if (to - from < n) {
                return null;
            }
            long windowSum = 0;
            for (int i = from; i < from + n; i++) {
                windowSum += lapTimes.get(i);
            }
            long best = windowSum;
            for (int i = from + n; i < to; i++) {
                windowSum += lapTimes.get(i) - lapTimes.get(i - n);
                if (windowSum < best) {
                    best = windowSum;
                }
            }
            return best;
        }

        private static Long smaller(Long a, Long b) {
            if (a == null) {
                return b;
            }
            return b == null ? a : Long.valueOf(Math.min(a, b));
        }
    }
}
