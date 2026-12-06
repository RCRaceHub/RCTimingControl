package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import dev.monkeypatch.rctiming.domain.scoring.RaceScoringConfig;

/**
 * Qualifying heats, then {@code finalsCount} finals scored on points (FORMAT-04). Heats run for
 * {@code heatDurationMinutes} with {@code qualifyingStartType}; finals run for {@code finalDurationMinutes} with
 * {@code finalsStartType}. {@code qualifyingHeats} and {@code finalsCount} are the round generator's starting numbers
 * in the browser form, which the official can change; the backend takes the counts from the generation request.
 *
 * <p>Durations are in minutes. {@code racePaddingMinutes} is kept so saved configs still load and is not
 * read (the gap between races is the event's auto run gap). {@code staggerIntervalSeconds} is the seconds between
 * car number calls in a stagger start and {@code qualifyingType} is how qualifying is ranked (see
 * {@link QualifyingType}). Unknown JSON properties are ignored, so older saved configs still load.
 *
 * <p>{@code bestHeatsCount} is how many of the qualifying rounds count when ranked round by round (0 counts them
 * all). {@code splitTiedPlaces} stops cars with identical laps and time sharing a place in a round, so the Nth car
 * in order scores N points. {@code brcaQualifying} applies the BRCA rules to round by round qualifying: a driver
 * with no laps scores the class's entries plus one, and a tie on points goes to the best single counting round,
 * then the second best, then the summed laps and the summed time of the counting rounds. All three are off (0 or
 * false) in configs saved before they existed, which keeps their behaviour.
 *
 * <p>{@code maxRaceWindowSeconds} is the longest a timed race may run, counted from the start of the race (from the
 * last car's start in a stagger start), whatever the cars are doing: when it is reached the race is finished and a
 * car that has not completed its last lap is left with the laps it had before the heat's duration ran out. 0 means
 * no limit, and the track's max last lap wait is the only backstop.
 *
 * <p>{@code carsPerFinal} is the cars on each final's grid (0 splits the field evenly), and {@code fillTopFirst}
 * fills the finals from the top, A with ranks 1 to {@code carsPerFinal}, B with the next block, and the lowest
 * final with whoever is left, instead of filling the lowest final first. Neither makes drivers bump up.
 *
 * <p>{@code finalLegs} is how many races the A final is run in (0 or 1 for one race) and {@code legsCounted} how many of
 * a driver's legs count towards their place (0 for all of them): in each leg a driver scores their finishing place and
 * the lowest total over the counting legs wins. Lower finals are always a single race.
 *
 * <p>{@code winnerScoresZeroInQualifying} and {@code winnerScoresZeroInLegs} make the winner of a qualifying round, or
 * of an A final leg, score 0 and the second place 2 (ROAR, EFRA qualifying, BRCA qualifying), rather than 1 and 2.
 *
 * <p>{@code doubleWinnerSitsOut} makes a driver who wins the first two legs of the A final sit out the third and score
 * the did-not-run points (ROAR); see {@code FinalLegSitOutService}.
 *
 * <p>{@code scoringSystemId} is the race scoring system (see {@code domain/scoring}) the format was set from, or null
 * when its scoring options were set by hand. When it is set, saving the template and giving it to an event class
 * copies the system's values over {@code bestHeatsCount}, {@code splitTiedPlaces}, {@code brcaQualifying}, {@code
 * maxRaceWindowSeconds}, {@code finalLegs}, {@code legsCounted}, {@code carsPerFinal}, {@code fillTopFirst}, the two
 * winner-scores-zero switches and {@code doubleWinnerSitsOut}, so the
 * scoring code keeps reading those fields and an event class keeps its own copy.
 *
 * <p>{@code pacing} holds the heat size and the gaps between races, which every heat-and-finals format shares (see
 * {@link Pacing}); its fields sit flat in the JSON, and a config saved without them reads the defaults.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PointsFinalsConfig(
    int qualifyingHeats,
    int finalsCount,
    int finalDurationMinutes,
    int heatDurationMinutes,
    StartType qualifyingStartType,
    StartType finalsStartType,
    QualifyingType qualifyingType,
    int racePaddingMinutes,
    int staggerIntervalSeconds,
    int bestHeatsCount,
    boolean splitTiedPlaces,
    boolean brcaQualifying,
    int maxRaceWindowSeconds,
    int carsPerFinal,
    boolean fillTopFirst,
    int finalLegs,
    int legsCounted,
    boolean winnerScoresZeroInQualifying,
    boolean winnerScoresZeroInLegs,
    boolean doubleWinnerSitsOut,
    boolean lastLegBreaksTies,
    Long scoringSystemId,
    @JsonUnwrapped Pacing pacing
) implements RaceFormatConfig {

    /** A config saved before heats had a size or a gap reads the default pacing. */
    public PointsFinalsConfig {
        pacing = pacing == null ? Pacing.DEFAULTS : pacing;
    }

    /** A config saved before the last-leg tie-break existed: ties go to the countback. */
    public PointsFinalsConfig(int qualifyingHeats, int finalsCount, int finalDurationMinutes, int heatDurationMinutes,
                              StartType qualifyingStartType, StartType finalsStartType, QualifyingType qualifyingType,
                              int racePaddingMinutes, int staggerIntervalSeconds, int bestHeatsCount,
                              boolean splitTiedPlaces, boolean brcaQualifying, int maxRaceWindowSeconds,
                              int carsPerFinal, boolean fillTopFirst, int finalLegs, int legsCounted,
                              boolean winnerScoresZeroInQualifying, boolean winnerScoresZeroInLegs,
                              boolean doubleWinnerSitsOut, Long scoringSystemId, Pacing pacing) {
        this(qualifyingHeats, finalsCount, finalDurationMinutes, heatDurationMinutes, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, bestHeatsCount,
                splitTiedPlaces, brcaQualifying, maxRaceWindowSeconds, carsPerFinal, fillTopFirst, finalLegs,
                legsCounted, winnerScoresZeroInQualifying, winnerScoresZeroInLegs, doubleWinnerSitsOut, false,
                scoringSystemId, pacing);
    }

    /** A config with a heat size and the default gaps between races. */
    public PointsFinalsConfig(int qualifyingHeats, int finalsCount, int finalDurationMinutes, int
                        heatDurationMinutes, StartType qualifyingStartType, StartType finalsStartType,
                        QualifyingType qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds, int
                        bestHeatsCount, boolean splitTiedPlaces, boolean brcaQualifying, int
                        maxRaceWindowSeconds, int carsPerFinal, boolean fillTopFirst, int finalLegs, int
                        legsCounted, Long scoringSystemId, int maxCarsPerHeat) {
        this(qualifyingHeats, finalsCount, finalDurationMinutes, heatDurationMinutes, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, bestHeatsCount,
                splitTiedPlaces, brcaQualifying, maxRaceWindowSeconds, carsPerFinal, fillTopFirst, finalLegs,
                legsCounted, false, false, false, false, scoringSystemId, new Pacing(maxCarsPerHeat, null, null));
    }

    /** A config without a heat size. */
    public PointsFinalsConfig(int qualifyingHeats, int finalsCount, int finalDurationMinutes,
                              int heatDurationMinutes, StartType qualifyingStartType, StartType finalsStartType,
                              QualifyingType qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds,
                              int bestHeatsCount, boolean splitTiedPlaces, boolean brcaQualifying,
                              int maxRaceWindowSeconds, int carsPerFinal, boolean fillTopFirst, int finalLegs,
                              int legsCounted, Long scoringSystemId) {
        this(qualifyingHeats, finalsCount, finalDurationMinutes, heatDurationMinutes, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, bestHeatsCount,
                splitTiedPlaces, brcaQualifying, maxRaceWindowSeconds, carsPerFinal, fillTopFirst, finalLegs,
                legsCounted, scoringSystemId, 0);
    }

    /** A config set by hand, with no scoring system. */
    public PointsFinalsConfig(int qualifyingHeats, int finalsCount, int finalDurationMinutes,
                              int heatDurationMinutes, StartType qualifyingStartType, StartType finalsStartType,
                              QualifyingType qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds,
                              int bestHeatsCount, boolean splitTiedPlaces, boolean brcaQualifying,
                              int maxRaceWindowSeconds, int carsPerFinal, boolean fillTopFirst, int finalLegs,
                              int legsCounted) {
        this(qualifyingHeats, finalsCount, finalDurationMinutes, heatDurationMinutes, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, bestHeatsCount,
                splitTiedPlaces, brcaQualifying, maxRaceWindowSeconds, carsPerFinal, fillTopFirst, finalLegs,
                legsCounted, null);
    }

    /** A config without the round by round scoring options: every round counts and the rules are today's. */
    public PointsFinalsConfig(int qualifyingHeats, int finalsCount, int finalDurationMinutes,
                              int heatDurationMinutes, StartType qualifyingStartType, StartType finalsStartType,
                              QualifyingType qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds) {
        this(qualifyingHeats, finalsCount, finalDurationMinutes, heatDurationMinutes, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, 0, false, false, 0, 0, false, 0, 0,
                null);
    }

    /**
     * This config with its scoring options and scoring system id replaced and everything else kept, so adding a field
     * to the record cannot be missed by a hand-written copy. Used when a template's scoring system is applied and
     * when it is exported (a system id is a row number in this club's database, so it is left out, {@code null}).
     *
     * @param scoring         the scoring options to take, or null to keep this config's own
     * @param scoringSystemId the scoring system the options came from, or null for none
     */
    public PointsFinalsConfig withScoring(RaceScoringConfig scoring, Long scoringSystemId) {
        return new PointsFinalsConfig(qualifyingHeats, finalsCount, finalDurationMinutes, heatDurationMinutes,
                qualifyingStartType, finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds,
                scoring == null ? bestHeatsCount : scoring.bestHeatsCount(),
                scoring == null ? splitTiedPlaces : scoring.splitTiedPlaces(),
                scoring == null ? brcaQualifying : scoring.brcaQualifying(),
                scoring == null ? maxRaceWindowSeconds : scoring.maxRaceWindowSeconds(),
                scoring == null ? carsPerFinal : scoring.carsPerFinal(),
                scoring == null ? fillTopFirst : scoring.fillTopFirst(),
                scoring == null ? finalLegs : scoring.finalLegs(),
                scoring == null ? legsCounted : scoring.legsCounted(),
                scoring == null ? winnerScoresZeroInQualifying : scoring.winnerScoresZeroInQualifying(),
                scoring == null ? winnerScoresZeroInLegs : scoring.winnerScoresZeroInLegs(),
                scoring == null ? doubleWinnerSitsOut : scoring.doubleWinnerSitsOut(),
                scoring == null ? lastLegBreaksTies : scoring.lastLegBreaksTies(),
                scoringSystemId, pacing);
    }
}
