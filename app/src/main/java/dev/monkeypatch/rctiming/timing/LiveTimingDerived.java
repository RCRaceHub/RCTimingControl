package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingDerivedDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;

import java.util.List;
import java.util.Map;

/**
 * Works out the live timing values that used to be calculated in the browser (#966): pace, the lap in progress, no
 * signal, predicted laps, places gained, the close flag, and the hold on laps down until every car has crossed once.
 * It is pure, with no Spring and no clock of its own: the caller says what time it is, so the timing thread, the
 * once-a-second tick and the boards' read all give the same answer and tests need no sleeping.
 *
 * <p>The rules are the ones {@code frontend/src/lib/lapProgress.ts} had, moved without change, so the boards look the
 * same. Times are milliseconds; clock times are UTC milliseconds, as {@code lastPassingTimeMs} is.
 */
public final class LiveTimingDerived {

    /** A car with no crossing for this many of its average laps counts as not seen by the decoder. */
    static final int NO_SIGNAL_LAPS = 3;
    /** The shortest silence that counts as no signal, so a quick average lap does not trip it. */
    static final long NO_SIGNAL_MIN_MS = 15_000;

    private LiveTimingDerived() {
    }

    /**
     * What the rules need to know about the race right now.
     *
     * @param nowMs       the timing laptop's clock now, in UTC milliseconds
     * @param runningSinceMs when the race clock last started counting, or null while it is stopped or held: the time
     *                    values are then left out, because nothing is lapping
     * @param remainingMs the race time left, or null for a race with no length (predicted laps are then left out)
     * @param lateMarginMs how far past its average a lap runs before it counts as late, the club's setting
     * @param closeGapMs  how near the car ahead counts as close; 0 or less switches the flag off
     * @param windowEndsMs each car's window end on the race clock by entry id, for a stagger start; empty otherwise
     */
    public record Context(long nowMs, Long runningSinceMs, Long remainingMs, long lateMarginMs, long closeGapMs,
                          Map<Long, Long> windowEndsMs) {

        /** A race with no stagger windows to show. */
        public Context(long nowMs, Long runningSinceMs, Long remainingMs, long lateMarginMs, long closeGapMs) {
            this(nowMs, runningSinceMs, remainingMs, lateMarginMs, closeGapMs, Map.of());
        }
    }

    /**
     * The rows with their derived values set and laps down held back until every car has had a lap counted. The input
     * order is kept. Safe to call with an empty list.
     */
    public static List<LiveTimingRowDto> apply(List<LiveTimingRowDto> rows, Context ctx) {
        boolean everyoneOffLapZero = rows.stream().allMatch(row -> row.lapsCompleted() >= 1);
        return rows.stream().map(row -> {
            boolean hold = !everyoneOffLapZero;
            int lapsDown = hold ? 0 : row.lapsDown();
            int intervalLapsDown = hold ? 0 : row.intervalLapsDown();
            return row.withDerived(derive(row, rows, ctx), lapsDown, intervalLapsDown);
        }).toList();
    }

    private static LiveTimingDerivedDto derive(LiveTimingRowDto row, List<LiveTimingRowDto> rows, Context ctx) {
        Long average = row.avgLapMs();
        boolean timed = ctx.runningSinceMs() != null && !row.finished() && average != null && average > 0
                && row.lastPassingTimeMs() > 0;
        String lapState = null;
        Long elapsed = null;
        String pace = null;
        boolean signalLost = false;
        Integer predicted = null;
        if (timed) {
            long since = ctx.nowMs() - Math.max(row.lastPassingTimeMs(), ctx.runningSinceMs());
            elapsed = Math.max(0, since);
            lapState = elapsed < average ? "under" : elapsed < average + ctx.lateMarginMs() ? "at" : "late";
            pace = !"late".equals(lapState) && (row.lastLapMs() == null || row.lastLapMs() <= average) ? "on" : "off";
            signalLost = elapsed > Math.max(NO_SIGNAL_LAPS * average, NO_SIGNAL_MIN_MS);
            if (ctx.remainingMs() != null && ctx.remainingMs() > 0) {
                // A timed race ends for a car on the first crossing after the time is up: every crossing in the time
                // left, plus the one after it
                predicted = (int) (row.lapsCompleted() + (elapsed + ctx.remainingMs()) / average + 1);
            }
        }
        Long gap = closeCandidateGapMs(row);
        return new LiveTimingDerivedDto(pace, lapState, elapsed, signalLost, predicted, placesGained(row, rows),
                gap != null && ctx.closeGapMs() > 0 && gap <= ctx.closeGapMs(), gap,
                ctx.windowEndsMs().get(row.entryId()));
    }

    /**
     * The gap to the car in front where the car could count as running close: on the same lap, with a lap counted.
     * Null for the leader, a car a lap or more down, a car that has finished and one with no lap counted yet, which
     * are never close.
     */
    static Long closeCandidateGapMs(LiveTimingRowDto row) {
        if (row.position() == 1 || row.intervalLapsDown() > 0 || row.finished() || row.lapsCompleted() < 1) {
            return null;
        }
        return row.gapToAheadMs();
    }

    /**
     * Places gained since the start: the car's grid place ranked among the cars that have a grid place, less its
     * position now. Null with no grid place.
     */
    static Integer placesGained(LiveTimingRowDto row, List<LiveTimingRowDto> rows) {
        Integer start = row.startPosition();
        if (start == null) {
            return null;
        }
        long gridRank = rows.stream().filter(r -> r.startPosition() != null && r.startPosition() <= start).count();
        return (int) gridRank - row.position();
    }
}
