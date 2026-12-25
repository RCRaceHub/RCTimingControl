package dev.monkeypatch.rctiming.query.racecontrol;

import java.util.List;

/**
 * A class's overall qualifying table: every driver ranked across all the class's finished qualifying heats, which
 * is the order the finals are seeded from.
 *
 * @param heatsFinished qualifying heats finished (an abandoned one counts, but its laps do not)
 * @param heatsTotal    qualifying heats the class has
 * @param finalsStarted whether a final has already left PENDING, after which the finals can't be seeded again
 * @param rankedBy      how the rows are ordered: {@code POINTS} (low points round by round), {@code FASTEST_LAP}
 *                      (best single lap), {@code CONSECUTIVE_LAPS} (best run of laps in a row) or {@code TOTAL_LAPS}
 *                      (most laps, then best lap, which is also what a round by round class shows before its first
 *                      round has finished)
 * @param consecutiveLaps the laps in a row {@code CONSECUTIVE_LAPS} adds up; null for any other ranking
 */
public record QualifyingTableDto(
        long eventClassId,
        String className,
        int heatsFinished,
        int heatsTotal,
        boolean finalsStarted,
        List<Row> rows,
        String rankedBy,
        Integer consecutiveLaps
) {
    /** A table with no ranking named, which reads as total laps. */
    public QualifyingTableDto(long eventClassId, String className, int heatsFinished, int heatsTotal,
                              boolean finalsStarted, List<Row> rows) {
        this(eventClassId, className, heatsFinished, heatsTotal, finalsStarted, rows, "TOTAL_LAPS", null);
    }

    /**
     * {@code bestLapMs} is null for a driver with no timed lap. {@code points} is the low-points total when the
     * class ranks qualifying round by round, else null. {@code rounds} is then the driver's place in each finished
     * round, in round order, with whether that round counts towards the total (empty otherwise). {@code carNumber}
     * is the driver's car number in the class's qualifying heats, null when none was recorded. {@code heat} is
     * the heat number when the class's heats are separate overall races (the positions then count from 1 in each
     * heat), else null. {@code championshipPoints} is what the driver's place in the table earns in the event's
     * championship, set only for a class with no finals (whose qualifying is its overall result) once all its heats
     * are finished; null otherwise. {@code bestRunMs} is the driver's quickest run of the table's consecutive laps in
     * a row, in milliseconds, for a {@code CONSECUTIVE_LAPS} table; null for a driver with no full run and for every
     * other ranking.
     */
    public record Row(int position, long entryId, String driverName, String carNumber, int lapsCompleted,
                      Long bestLapMs, Integer points, List<RoundPlace> rounds, Integer heat,
                      Integer championshipPoints, Long bestRunMs) {

        /** A row with no best run. */
        public Row(int position, long entryId, String driverName, String carNumber, int lapsCompleted,
                   Long bestLapMs, Integer points, List<RoundPlace> rounds, Integer heat,
                   Integer championshipPoints) {
            this(position, entryId, driverName, carNumber, lapsCompleted, bestLapMs, points, rounds, heat,
                    championshipPoints, null);
        }
    }

    /** A driver's place in one finished round; {@code counted} is false for a round that was dropped. */
    public record RoundPlace(int place, boolean counted) {}
}
