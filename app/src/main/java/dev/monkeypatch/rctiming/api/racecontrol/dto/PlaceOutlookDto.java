package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.query.prediction.PlaceOutlook;

import java.util.List;

/**
 * The place outlook of one event class, for race control's Outlook panel.
 *
 * @param available      false when the class is not ranked by low points, so there is nothing to project
 * @param roundsToRun    qualifying rounds not yet scored
 * @param hasFinals      whether the class has finals, so the final letters mean something
 * @param championship   the championship the event counts towards for this class, or null for none
 * @param drivers        one row per driver in qualifying order
 */
public record PlaceOutlookDto(boolean available, int roundsToRun, boolean hasFinals, String championship,
                              List<Driver> drivers) {

    /**
     * One driver's projection: see {@link dev.monkeypatch.rctiming.query.prediction.PlacePredictor.Prediction}.
     * The finals are empty strings for a class with no finals.
     */
    public record Driver(long entryId, String displayName, int rank, int bestRank, int worstRank,
                         String projectedFinal, String bestFinal, String worstFinal, boolean locked,
                         boolean canBump, Integer champNow, Integer champProjected, List<Need> needs) {
    }

    /** To finish {@code position} or better in the championship, the worst event place that does it (0: none). */
    public record Need(int position, int worstPlace) {
    }

    public static PlaceOutlookDto from(PlaceOutlook outlook) {
        return new PlaceOutlookDto(outlook.available(), outlook.roundsToRun(), outlook.hasFinals(),
                outlook.championship() == null ? null : outlook.championship().name(),
                outlook.drivers().stream()
                        .map(d -> new Driver(d.entryId(), d.displayName(), d.rank(), d.bestRank(), d.worstRank(),
                                d.projectedFinal(), d.bestFinal(), d.worstFinal(), d.locked(), d.canBump(),
                                d.champNow(), d.champProjected(),
                                d.needs().stream().map(n -> new Need(n.position(), n.worstPlace())).toList()))
                        .toList());
    }
}
