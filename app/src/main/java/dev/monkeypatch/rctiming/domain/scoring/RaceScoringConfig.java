package dev.monkeypatch.rctiming.domain.scoring;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * How an event's races are scored. {@link Classic} is today's behaviour, with each option set by its own field;
 * {@link Brca} is the BRCA 1/10 off-road rules, which also turn on the BRCA qualifying tie-break and flat DNS points, and
 * {@link Roar} is the ROAR electric rules, which use the same tie-break and flat points.
 * Both carry the same fields, which are the Points Finals settings that decide scoring and not the finals layout
 * defaults: {@code bestHeatsCount} (rounds that count, 0 for all), {@code splitTiedPlaces}, {@code
 * maxRaceWindowSeconds} (0 for no limit), {@code finalLegs} (A final legs, 1 for one race) and {@code legsCounted}
 * (legs that count, 0 for all). {@code carsPerFinal} (0 splits the field evenly) and {@code fillTopFirst} are
 * defaults for the finals layout that the system offers a format, because choosing BRCA should still fill 10 cars and
 * fill A first.
 *
 * <p>A Points Finals format picks a system by id; its values are copied into the format when it is saved and into the
 * event class when it is added (see {@code RaceFormatService#resolveScoring}).
 */
public sealed interface RaceScoringConfig extends ScoringConfig {

    int bestHeatsCount();

    boolean splitTiedPlaces();

    int maxRaceWindowSeconds();

    int finalLegs();

    int legsCounted();

    int carsPerFinal();

    boolean fillTopFirst();

    /**
     * Whether the winner of a qualifying round scores 0 and the second place 2, rather than 1 and 2 (ROAR 14.3.6, EFRA
     * and BRCA 15.25: "0 for the top qualifier, 2 for second, 3 for third"). Read when round by round qualifying is
     * scored; a file that leaves it out counts as false.
     */
    boolean winnerScoresZeroInQualifying();

    /** The same for each leg of an A final run in legs (ROAR triple A main: 0, 2, 3; BRCA and EFRA legs: 1, 2, 3). */
    boolean winnerScoresZeroInLegs();

    /**
     * Whether a driver who wins the first two legs of an A final sits out the third and scores the did-not-run points
     * (ROAR 14.3.7 and 8.8.6). Applied when the second leg finishes; a file that leaves it out counts as false.
     */
    boolean doubleWinnerSitsOut();

    /**
     * Whether a tie on leg points goes to the driver who placed better in the last leg run, before the countback
     * (Reedy open: "the higher finishing position in the second main determines the tie breaker"). A file that leaves
     * it out counts as false.
     */
    boolean lastLegBreaksTies();

    @Override
    default ScoringKind kind() {
        return ScoringKind.RACE;
    }

    /** Whether the BRCA qualifying rules apply: flat DNS points and the countback tie-break. */
    @JsonIgnore
    boolean brcaQualifying();

    @Override
    default void validate() {
        range("bestHeatsCount", bestHeatsCount(), 0, 50);
        range("maxRaceWindowSeconds", maxRaceWindowSeconds(), 0, 24 * 3600);
        range("finalLegs", finalLegs(), 1, 10);
        range("legsCounted", legsCounted(), 0, finalLegs());
        range("carsPerFinal", carsPerFinal(), 0, 50);
    }

    private static void range(String field, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
    }

    /** Today's scoring, option by option. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Classic(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs,
                   int legsCounted, int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                   boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut, boolean lastLegBreaksTies)
            implements RaceScoringConfig {
        /** A system saved before the last-leg tie-break existed: ties go to the countback. */
        public Classic(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, doubleWinnerSitsOut, false);
        }

        /** A system saved before the sit-out rule existed: nobody sits out. */
        public Classic(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, false, false);
        }

        @Override
        public boolean brcaQualifying() {
            return false;
        }
    }

    /** The BRCA 1/10 off-road rules. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Brca(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs,
                int legsCounted, int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut, boolean lastLegBreaksTies)
            implements RaceScoringConfig {
        /** A system saved before the last-leg tie-break existed: ties go to the countback. */
        public Brca(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, doubleWinnerSitsOut, false);
        }

        /** A system saved before the sit-out rule existed: nobody sits out. */
        public Brca(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, false, false);
        }

        @Override
        public boolean brcaQualifying() {
            return true;
        }
    }

    /**
     * The ROAR electric rules: Qual-Points of 0, 2, 3 and so on, the best rounds counting, and A final legs (the triple
     * A main) scored the same way. A driver with no laps scores every entry plus one, and a tie on points goes to the
     * best single round, then the laps and time of the counting rounds, as the BRCA tie-break does, which is how ROAR
     * 14.3.6 reads. See {@code docs/scoring-references.md}.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Roar(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs,
                int legsCounted, int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut, boolean lastLegBreaksTies)
            implements RaceScoringConfig {
        /** A system saved before the last-leg tie-break existed: ties go to the countback. */
        public Roar(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, doubleWinnerSitsOut, false);
        }

        /** A system saved before the sit-out rule existed: nobody sits out. */
        public Roar(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, false, false);
        }

        @Override
        public boolean brcaQualifying() {
            return true;
        }
    }

    /**
     * The EFRA electric rules: Qual-Points of 0, 2, 3 and so on with the best 3 of 5 rounds counting (from the club's
     * EFRA spec, not rule text), and final legs scored 1, 2, 3 with the best 2 of 3 counting (EFRA Handbook 2026
     * Appendix 3, 10.3 to 10.5). Reads the same round and leg settings as {@link Roar}. What is and is not sourced is
     * in {@code docs/scoring-references.md}.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Efra(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs,
                int legsCounted, int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut, boolean lastLegBreaksTies)
            implements RaceScoringConfig {
        /** A system saved before the last-leg tie-break existed: ties go to the countback. */
        public Efra(int bestHeatsCount, boolean splitTiedPlaces, int maxRaceWindowSeconds, int finalLegs, int legsCounted,
                  int carsPerFinal, boolean fillTopFirst, boolean winnerScoresZeroInQualifying,
                  boolean winnerScoresZeroInLegs, boolean doubleWinnerSitsOut) {
            this(bestHeatsCount, splitTiedPlaces, maxRaceWindowSeconds, finalLegs, legsCounted, carsPerFinal,
                    fillTopFirst, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, doubleWinnerSitsOut, false);
        }

        @Override
        public boolean brcaQualifying() {
            return true;
        }
    }
}
