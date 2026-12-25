package dev.monkeypatch.rctiming.query.championship;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Scores hypothetical places for one event into a class's championship table, for the place predictions: what each
 * driver's position would be if everyone finished the event where {@code projectedPlaces} says, and what a driver
 * would need to finish to hold or better their position. Pure and Spring-free; the read service feeds it the class's
 * standings so far and the projected places from {@link dev.monkeypatch.rctiming.query.prediction.PlacePredictor}.
 *
 * <p>Best X, the points scale and the countback tie-break are applied by {@link StandingsRanking}, the same code
 * {@link ChampionshipStandingsQuery} ranks the real standings with. Bonuses a driver already earned are kept as they
 * are; a TQ or A-final bonus the event may still add is not projected.
 */
public final class ChampionshipProjection {

    private ChampionshipProjection() {}

    /**
     * What happens to a driver's championship position at each event place they could take.
     *
     * @param driverId        the driver
     * @param projectedPlace  the place the projection gives them, 0 when they are not in the projection
     * @param positionByPlace championship position if they finish 1st, 2nd, and so on (index 0 is 1st place),
     *                        with every rival held at their projected place
     */
    public record Needs(Long driverId, int projectedPlace, List<Integer> positionByPlace) {

        /** The championship position the driver ends in at their projected place. */
        public int projectedPosition() {
            return projectedPlace > 0 && projectedPlace <= positionByPlace.size()
                    ? positionByPlace.get(projectedPlace - 1) : 0;
        }

        /**
         * The worst event place that still gives {@code position} or better.
         *
         * @return the place, or 0 when even winning the event does not reach that position
         */
        public int worstPlaceFor(int position) {
            int worst = 0;
            for (int i = 0; i < positionByPlace.size(); i++) {
                if (positionByPlace.get(i) <= position) {
                    worst = i + 1;
                }
            }
            return worst;
        }
    }

    /**
     * The class table with one more round scored.
     *
     * @param before          the class's rows from the standings so far (any positions; rounds as scored)
     * @param bestX           rounds that count, or null for every round
     * @param pointsScale     points for each event place; a place not listed scores 0
     * @param roundNumber     number of the round being projected, after the rounds in {@code before}
     * @param eventId         the event being projected
     * @param eventName       its name, carried on the round
     * @param projectedPlaces entry place by driver for the event; a driver missing from it does not score the round
     * @return the ranked rows, positions shared on points and countback as in the real table
     */
    public static List<StandingsRowDto> project(List<StandingsRowDto> before, Integer bestX,
                                                Map<Integer, Integer> pointsScale, int roundNumber, Long eventId,
                                                String eventName, Map<Long, Integer> projectedPlaces) {
        List<StandingsRowDto> rows = new ArrayList<>();
        for (StandingsRowDto row : before) {
            // Bonuses already earned: the total less the points of the rounds that counted
            int counted = row.rounds().stream().filter(r -> !r.dropped() && !r.excluded())
                    .mapToInt(RoundResultDto::points).sum();
            int bonuses = row.totalPoints() - counted;
            List<RoundResultDto> rounds = new ArrayList<>();
            for (RoundResultDto r : row.rounds()) {
                rounds.add(new RoundResultDto(r.roundNumber(), r.eventId(), r.eventName(), r.position(), r.points(),
                        r.excluded(), false));
            }
            Integer place = projectedPlaces.get(row.driverId());
            if (place != null) {
                rounds.add(new RoundResultDto(roundNumber, eventId, eventName, place,
                        pointsScale.getOrDefault(place, 0), false, false));
            }
            List<RoundResultDto> marked = StandingsRanking.dropWorst(rounds, bestX);
            int total = bonuses + marked.stream().filter(r -> !r.dropped() && !r.excluded())
                    .mapToInt(RoundResultDto::points).sum();
            rows.add(new StandingsRowDto(row.driverId(), row.displayName(), row.racingClassId(), total, 0, marked,
                    row.category()));
        }
        return StandingsRanking.rank(rows);
    }

    /**
     * What each driver needs: for every event place the driver could take, their championship position, with the
     * rivals held at their projected places.
     *
     * @param field the number of event places to try (the size of the field)
     * @see #project
     */
    public static List<Needs> needs(List<StandingsRowDto> before, Integer bestX, Map<Integer, Integer> pointsScale,
                                    int roundNumber, Long eventId, String eventName,
                                    Map<Long, Integer> projectedPlaces, int field) {
        List<Needs> out = new ArrayList<>();
        for (StandingsRowDto row : before) {
            Long driverId = row.driverId();
            List<Integer> byPlace = new ArrayList<>();
            for (int place = 1; place <= field; place++) {
                Map<Long, Integer> places = new HashMap<>(projectedPlaces);
                places.put(driverId, place);
                byPlace.add(project(before, bestX, pointsScale, roundNumber, eventId, eventName, places).stream()
                        .filter(r -> r.driverId().equals(driverId)).findFirst().orElseThrow().position());
            }
            out.add(new Needs(driverId, projectedPlaces.getOrDefault(driverId, 0), byPlace));
        }
        return out;
    }
}
