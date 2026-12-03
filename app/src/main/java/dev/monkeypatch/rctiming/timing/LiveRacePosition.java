package dev.monkeypatch.rctiming.timing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * In-memory per-entry position within a live race.
 * Not persisted — held inside LiveRaceState during the race.
 *
 * <p>A plain mutable holder with no locking of its own: {@link LiveRaceState} owns every instance and only touches
 * it while holding its own lock. Times are in milliseconds; {@code lastPassingTimeMs} is the passing's UTC time
 * converted from the decoder's microseconds.
 */
public class LiveRacePosition {

    long entryId;
    int lapsCompleted;
    long lastPassingTimeMs;
    long firstPassingTimeMs;
    Long lastLapMs;
    Long bestLapMs;
    int lapCount;
    long lapSumMs;
    private final List<Long> lapTimes = new ArrayList<>();
    /** UTC time, in milliseconds, of the car's last decoder passing that counted; 0 before one has. Used to drop a hand tap that repeats it. */
    long lastDecoderPassingMs;
    /** UTC time, in milliseconds, of the car's last hand-counted lap that no decoder passing has yet confirmed; 0 if none. */
    long lastManualPassingMs;
    /** Whether the car's next timed lap starts from a hand tap, so its time is not accurate enough for best or average lap. */
    boolean afterManual;
    /** Indexes into {@link #lapTimes} of the laps that were timed by hand. */
    private final Set<Integer> manualLapIndexes = new HashSet<>();

    public long getEntryId() { return entryId; }
    public void setEntryId(long entryId) { this.entryId = entryId; }

    public int getLapsCompleted() { return lapsCompleted; }
    public void setLapsCompleted(int lapsCompleted) { this.lapsCompleted = lapsCompleted; }

    public long getLastPassingTimeMs() { return lastPassingTimeMs; }
    public void setLastPassingTimeMs(long lastPassingTimeMs) { this.lastPassingTimeMs = lastPassingTimeMs; }

    /** The UTC time of the car's first counted passing, where its first lap starts; 0 before it has crossed. */
    public long getFirstPassingTimeMs() { return firstPassingTimeMs; }
    public void setFirstPassingTimeMs(long firstPassingTimeMs) { this.firstPassingTimeMs = firstPassingTimeMs; }

    public Long getLastLapMs() { return lastLapMs; }
    public void setLastLapMs(Long lastLapMs) { this.lastLapMs = lastLapMs; }

    public Long getBestLapMs() { return bestLapMs; }
    public void setBestLapMs(Long bestLapMs) { this.bestLapMs = bestLapMs; }

    /** Adds one valid lap to the running average. */
    public void accumulateLap(long lapMs) {
        lapCount++;
        lapSumMs += lapMs;
    }

    /** Running average of all valid lap times, or null if no laps recorded yet. */
    public Long getAvgLapMs() {
        return lapCount > 0 ? lapSumMs / lapCount : null;
    }

    /** Returns the live list of individual lap durations in chronological order. */
    public List<Long> getLapTimes() { return lapTimes; }

    /** Indexes into {@link #getLapTimes()} of the hand-timed laps; they count for laps and position, not best or average. */
    public Set<Integer> getManualLapIndexes() { return manualLapIndexes; }
}
