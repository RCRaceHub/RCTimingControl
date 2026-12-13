package dev.monkeypatch.rctiming.query.racecontrol;

import java.util.List;

/**
 * A finished heat's laps for the lap review screen (#956). {@code roundLocked} is true when a later round of the
 * event has started, so splitting needs an admin's unlock. {@code candidateCount} is how many laps are flagged as
 * possibly missed, across all cars, and {@code shortLapCount} how many are flagged as possibly counted twice. Times are milliseconds.
 */
public record LapReview(
        long raceId,
        String raceLabel,
        boolean roundLocked,
        int candidateCount,
        int shortLapCount,
        List<Car> cars
) {

    /**
     * One car's laps with any splits applied; {@code lapCount} counts the laps after splitting.
     * {@code marshalLapsAfterFinish} is the net laps a marshal added or took off after the finish, which the result
     * already includes, so the screen can warn before a split counts the same missed crossing twice.
     */
    public record Car(long entryId, String driverName, String carNumber, int lapCount, Long bestLapMs,
                      int marshalLapsAfterFinish, List<Lap> laps) {}

    /**
     * One lap. {@code lapNumber} is its number in the timed result, which is what a split names;
     * {@code displayNumber} is its place in the list once splits are counted. {@code estimated} marks the two parts
     * of a split lap. {@code flagged} laps carry {@code suggestedFirstPartMs} and the car's {@code medianMs}.
     * {@code shortLap} marks a lap much shorter than the car's usual one that, with the next lap, makes one normal lap
     * ({@code combinedMs}), which is probably a crossing counted twice (#1037).
     * {@code part} is 0 for an ordinary lap and 1 or 2 for the first or second part of a split one.
     */
    public record Lap(int displayNumber, int lapNumber, long timeMs, boolean estimated, int part, boolean flagged,
                      Long suggestedFirstPartMs, Long medianMs, boolean canSplit, boolean shortLap,
                      Long combinedMs) {}
}
