package dev.monkeypatch.rctiming.query.prediction;

import java.util.List;

/**
 * What {@link PlaceOutlookQuery} answers for one event class.
 *
 * @param available   false when the class is not ranked by low points, or has no qualifying result yet
 * @param roundsToRun qualifying rounds not yet scored
 * @param hasFinals   whether the class has finals
 * @param drivers     the drivers in qualifying order, with their names
 * @param championship the championship the event counts towards for this class, or null when there is none
 */
public record PlaceOutlook(boolean available, int roundsToRun, boolean hasFinals, List<Driver> drivers,
                           Championship championship) {

    /** The championship the projection is scored in: its name. */
    public record Championship(String name) {
    }

    /**
     * What a driver needs in the championship: to finish in {@code position} or better, the worst event place that
     * does it, or 0 when even winning the event is not enough. Rivals are held at their projected places.
     */
    public record Need(int position, int worstPlace) {
    }

    /** A {@link PlacePredictor.Prediction} with the driver's display name (officials' screens only). */
    public record Driver(long entryId, String displayName, int rank, int bestRank, int worstRank,
                         String projectedFinal, String bestFinal, String worstFinal, boolean locked,
                         boolean canBump, Integer champNow, Integer champProjected, List<Need> needs) {
    }

    /** The outlook of a class with nothing to project. */
    public static PlaceOutlook unavailable() {
        return new PlaceOutlook(false, 0, false, List.of(), null);
    }
}
