package dev.monkeypatch.rctiming.timing.voice;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import dev.monkeypatch.rctiming.timing.voice.DriverCue.Segment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out what each car's earpiece should hear (the driver voice experiment, #1007) by comparing each new live
 * timing table with the one before. One builder belongs to one race. It is plain Java with no Spring and no clock, so
 * it is tested by feeding it tables.
 *
 * <p>The decoder sees a car only at the line, so a car gets one cue each time a lap is counted for it, plus one when
 * a time penalty is added and one when it takes the flag. A lap cue holds the lap time, how it compares with the car's
 * best, a change of place, and the gaps to the car ahead and the car behind with whether each is closing. The gap to
 * the car behind is the one measured when that car last crossed, so it can be up to a lap old; the gap ahead is
 * measured at this crossing.
 *
 * <p>The first table only records where everyone is, so a race picked up part-way after a restart does not speak.
 * A table where a car has fewer laps than before (a restart, or a lap taken off) starts the builder again silently.
 * Not thread-safe: the caller holds the race's send lock, which already serialises its tables.
 */
public class DriverCueBuilder {

    /** A gap that moved by less than this (ms) between laps is neither closing nor opening. */
    static final long TREND_THRESHOLD_MS = 100;

    /** A lap this much slower than the car's best is not worth a "plus" call (ms). */
    private static final long MAX_DELTA_MS = 10_000;

    /** What was true of one car the last time we looked. */
    private record Memory(int lapsCompleted, int position, Long gapAheadMs, Long gapBehindMs, long penaltyMs,
                          boolean finished) {
    }

    private final Map<Long, Memory> memory = new HashMap<>();
    private boolean seeded;

    /**
     * Compares {@code rows} with the previous table and returns the cues to send, in the order of the table.
     *
     * @param rows  the race's table, best placed first
     * @param nowMs the time to stamp the cues with, in UTC milliseconds
     */
    public List<DriverCue> advance(List<LiveTimingRowDto> rows, long nowMs) {
        List<DriverCue> cues = new ArrayList<>();
        if (lapsWentBack(rows)) {
            // A restart, or a lap taken off by a marshal: start again from this table without speaking about it
            memory.clear();
            seeded = false;
        }
        Map<Long, Memory> next = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            LiveTimingRowDto row = rows.get(i);
            LiveTimingRowDto ahead = i > 0 ? rows.get(i - 1) : null;
            LiveTimingRowDto behind = i + 1 < rows.size() ? rows.get(i + 1) : null;
            Long gapAhead = sameLapGap(row, ahead);
            Long gapBehind = behind == null ? null : sameLapGap(behind, row);
            Memory before = memory.get(row.entryId());
            if (seeded) {
                Memory was = before != null ? before : new Memory(0, 0, null, null, 0, false);
                cueFor(row, was, ahead, behind, gapAhead, gapBehind, nowMs, cues);
            }
            // The gaps are kept from the car's last counted lap, so "closing" compares one lap with the next and
            // not whatever the table said when the other car happened to cross
            boolean lapCounted = before == null || row.lapsCompleted() > before.lapsCompleted();
            next.put(row.entryId(), new Memory(row.lapsCompleted(), row.position(),
                    lapCounted ? gapAhead : before.gapAheadMs(), lapCounted ? gapBehind : before.gapBehindMs(),
                    row.timePenaltyMs(), row.finished()));
        }
        memory.clear();
        memory.putAll(next);
        seeded = true;
        return cues;
    }

    /** Whether any car has fewer laps than when we last looked. */
    private boolean lapsWentBack(List<LiveTimingRowDto> rows) {
        return rows.stream().anyMatch(row -> {
            Memory was = memory.get(row.entryId());
            return was != null && row.lapsCompleted() < was.lapsCompleted();
        });
    }

    private void cueFor(LiveTimingRowDto row, Memory was, LiveTimingRowDto ahead, LiveTimingRowDto behind,
                        Long gapAhead, Long gapBehind, long nowMs, List<DriverCue> cues) {
        boolean lapCounted = row.lapsCompleted() > was.lapsCompleted() && row.lapsCompleted() >= 1;
        boolean flagged = row.finished() && !was.finished();
        List<Segment> segments = new ArrayList<>();
        if (lapCounted && row.lastLapMs() != null) {
            segments.add(Segment.of("lap", SpokenNumbers.duration(row.lastLapMs())));
            Segment best = bestSegment(row);
            if (best != null) {
                segments.add(best);
            }
        }
        if (lapCounted && !flagged && was.position() > 0 && row.position() != was.position()
                && row.lapsCompleted() >= 2) {
            segments.add(Segment.of("position", (row.position() < was.position() ? "up to " : "down to ")
                    + SpokenNumbers.place(row.position())));
        }
        if (flagged) {
            segments.add(Segment.of("flag", "Flag. Finished " + SpokenNumbers.place(row.position())));
        } else if (lapCounted && !row.finished()) {
            addGap(segments, "ahead", ahead, gapAhead, was.gapAheadMs(), true);
            addGap(segments, "behind", behind, gapBehind, was.gapBehindMs(), false);
        }
        if (!segments.isEmpty()) {
            cues.add(DriverCue.of(nowMs, row.entryId(), flagged ? "flag" : "lap", segments));
        }
        if (row.timePenaltyMs() > was.penaltyMs()) {
            long added = row.timePenaltyMs() - was.penaltyMs();
            long seconds = Math.max(1, Math.round(added / 1000.0));
            cues.add(DriverCue.of(nowMs, row.entryId(), "penalty", List.of(Segment.of("penalty",
                    "Penalty, " + seconds + (seconds == 1 ? " second" : " seconds")))));
        }
    }

    /** "personal best", "fastest lap" or "plus ..." against the car's own best, null when there is nothing to say. */
    private static Segment bestSegment(LiveTimingRowDto row) {
        Long last = row.lastLapMs();
        Long best = row.bestLapMs();
        if (last == null || best == null || row.lapsCompleted() < 2) {
            return null;
        }
        if (last.equals(row.overallFastestLapMs())) {
            return Segment.of("best", "fastest lap");
        }
        if (last <= best) {
            return Segment.of("best", "personal best");
        }
        long delta = last - best;
        return delta < MAX_DELTA_MS ? Segment.of("best", "plus " + SpokenNumbers.duration(delta)) : null;
    }

    private static void addGap(List<Segment> segments, String kind, LiveTimingRowDto other, Long gapMs, Long previousMs,
                               boolean ahead) {
        if (other == null || gapMs == null) {
            return;
        }
        boolean closing = previousMs != null && gapMs <= previousMs - TREND_THRESHOLD_MS;
        boolean opening = previousMs != null && gapMs >= previousMs + TREND_THRESHOLD_MS;
        String trend = closing ? ", closing" : (opening && ahead ? ", pulling away" : "");
        segments.add(new Segment(kind, other.driverName() + ", " + SpokenNumbers.duration(gapMs) + " " + kind + trend,
                gapMs, closing));
    }

    /**
     * The time gap from {@code front} back to {@code row}, only when both are on the same lap and the row carries a
     * gap, else null (the leader, a lapped car, or a table with no gaps yet).
     */
    private static Long sameLapGap(LiveTimingRowDto row, LiveTimingRowDto front) {
        if (front == null || row.gapToAheadMs() == null || row.intervalLapsDown() != 0) {
            return null;
        }
        return row.gapToAheadMs();
    }
}
