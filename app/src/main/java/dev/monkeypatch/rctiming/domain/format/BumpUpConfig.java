package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import dev.monkeypatch.rctiming.domain.scoring.RaceScoringConfig;

/**
 * Qualifying heats then bump-up finals (FORMAT-02, FORMAT-12): {@code qualifyingHeats} heats of
 * {@code heatDurationMinutes}, of which the best {@code bestHeatsCount} are meant to count. {@code gridSize} is the
 * racers per final and {@code bumpSpots} the places in each higher final filled by the final below. Heats take
 * {@code qualifyingStartType} and finals {@code finalsStartType}. The number of finals comes from the entry count at
 * event time, not from the config.
 *
 * <p>Durations are in minutes. {@code racePaddingMinutes} is kept so saved configs still load and is not
 * read (the gap between races is the event's auto run gap). {@code staggerIntervalSeconds} is the seconds between
 * car number calls in a stagger start and {@code qualifyingType} is how qualifying is ranked (see
 * {@link QualifyingType}). Unknown JSON properties are ignored, so older saved configs still load.
 *
 * <p>{@code finalsRounds} is how many times the whole set of finals is run, lowest final first with bump-ups
 * inside each round (0 or 1 for once, at most 10), and {@code finalsRoundsCounted} how many of those rounds count
 * towards the class's finals result (0 for all). Both are 0 in configs saved before they existed (#865).
 *
 * <p>{@code finalLegs} is how many races the A final is run in (0 or 1 for one race): the triple A main of ROAR
 * (3) or the double A of Reedy open (2). The lower finals run once, the bump-ups settle into the A grid first, and
 * the later legs copy that grid. It is not {@code finalsRounds}, which reruns every final. {@code legsCounted} is how
 * many of a driver's legs count (0 for all), as for {@link PointsFinalsConfig}. A format cannot run both several
 * rounds of finals and several legs.
 *
 * <p>{@code splitTiedPlaces} and {@code brcaQualifying} are the round by round qualifying options of
 * {@link PointsFinalsConfig}, and {@code winnerScoresZeroInQualifying} and {@code winnerScoresZeroInLegs} make the
 * winner of a qualifying round or an A final leg score 0 (ROAR, EFRA). {@code scoringSystemId} is the race scoring
 * system the format was set from, or null when set by hand; when set, saving the template and giving it to an event
 * class copies the system's {@code bestHeatsCount}, {@code splitTiedPlaces}, {@code brcaQualifying},
 * {@code finalLegs}, {@code legsCounted} and the two winner switches over the format's own, as for
 * {@link PointsFinalsConfig}. The system's finals layout defaults and race window do not apply to a Bump Up format.
 * {@code lastLegBreaksTies} sends a tie on leg points to the driver who placed better in the last leg (Reedy open).
 * {@code doubleWinnerSitsOut} makes a driver who wins the first two A final legs sit out the third (ROAR; see
 * {@code FinalLegSitOutService}). All are off (0, false or null) in configs saved before they existed.
 *
 * <p>{@code qualifyingHeats} is the round generator's starting number of qualifying rounds in the browser form, which
 * the official can change; the backend does not read it. {@code gridSize} and {@code bumpSpots} lay out the finals
 * ({@code AutoFinalsSeedingService}); {@code bestHeatsCount} is read by qualifying scoring.
 *
 * <p>{@code pacing} holds the heat size and the gaps between races, which every heat-and-finals format shares (see
 * {@link Pacing}); its fields sit flat in the JSON, and a config saved without them reads the defaults.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BumpUpConfig(
    int qualifyingHeats,
    int heatDurationMinutes,
    int bestHeatsCount,
    int gridSize,
    int bumpSpots,
    StartType qualifyingStartType,
    StartType finalsStartType,
    QualifyingType qualifyingType,
    int racePaddingMinutes,
    int staggerIntervalSeconds,
    int finalsRounds,
    int finalsRoundsCounted,
    boolean splitTiedPlaces,
    boolean brcaQualifying,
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
    public BumpUpConfig {
        pacing = pacing == null ? Pacing.DEFAULTS : pacing;
    }

    /** A config saved before the last-leg tie-break existed: ties go to the countback. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int bumpSpots,
                        StartType qualifyingStartType, StartType finalsStartType, QualifyingType qualifyingType,
                        int racePaddingMinutes, int staggerIntervalSeconds, int finalsRounds, int finalsRoundsCounted,
                        boolean splitTiedPlaces, boolean brcaQualifying, int finalLegs, int legsCounted,
                        boolean winnerScoresZeroInQualifying, boolean winnerScoresZeroInLegs,
                        boolean doubleWinnerSitsOut, Long scoringSystemId, Pacing pacing) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsRounds,
                finalsRoundsCounted, splitTiedPlaces, brcaQualifying, finalLegs, legsCounted,
                winnerScoresZeroInQualifying, winnerScoresZeroInLegs, doubleWinnerSitsOut, false, scoringSystemId,
                pacing);
    }

    /** A config with a heat size and the default gaps between races. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int
                        bumpSpots, StartType qualifyingStartType, StartType finalsStartType, QualifyingType
                        qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds, int finalsRounds,
                        int finalsRoundsCounted, int maxCarsPerHeat) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsRounds,
                finalsRoundsCounted, false, false, 0, 0, false, false, false, false, null,
                new Pacing(maxCarsPerHeat, null, null));
    }

    /** A config with its own pacing and no scoring options. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int bumpSpots,
                        StartType qualifyingStartType, StartType finalsStartType, QualifyingType qualifyingType,
                        int racePaddingMinutes, int staggerIntervalSeconds, int finalsRounds, int finalsRoundsCounted,
                        Pacing pacing) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsRounds,
                finalsRoundsCounted, false, false, 0, 0, false, false, false, false, null, pacing);
    }

    /**
     * This config with its scoring options and scoring system id replaced and everything else kept, so adding a
     * field to the record cannot be missed by a hand-written copy. Used when a template's scoring system is applied
     * and when it is exported (a system id is a row number in this club's database, so it is left out, {@code null}).
     *
     * @param scoring         the scoring options to take, or null to keep this config's own; a config that runs
     *                        rounds of finals keeps them and takes no A final legs from the system
     * @param scoringSystemId the scoring system the options came from, or null for none
     */
    public BumpUpConfig withScoring(RaceScoringConfig scoring, Long scoringSystemId) {
        // A format cannot have both, and the rounds are the official's own choice, so they beat the system's legs
        boolean roundsBeatLegs = scoring != null && scoring.finalLegs() > 1 && finalsRounds > 1;
        return new BumpUpConfig(qualifyingHeats, heatDurationMinutes,
                scoring == null ? bestHeatsCount : scoring.bestHeatsCount(), gridSize, bumpSpots,
                qualifyingStartType, finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds,
                finalsRounds, finalsRoundsCounted,
                scoring == null ? splitTiedPlaces : scoring.splitTiedPlaces(),
                scoring == null ? brcaQualifying : scoring.brcaQualifying(),
                scoring == null ? finalLegs : roundsBeatLegs ? 0 : scoring.finalLegs(),
                scoring == null ? legsCounted : roundsBeatLegs ? 0 : scoring.legsCounted(),
                scoring == null ? winnerScoresZeroInQualifying : scoring.winnerScoresZeroInQualifying(),
                scoring == null ? winnerScoresZeroInLegs : scoring.winnerScoresZeroInLegs(),
                scoring == null ? doubleWinnerSitsOut : scoring.doubleWinnerSitsOut(),
                scoring == null ? lastLegBreaksTies : scoring.lastLegBreaksTies(),
                scoringSystemId, pacing);
    }

    /** A config without a heat size. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int bumpSpots,
                        StartType qualifyingStartType, StartType finalsStartType, QualifyingType qualifyingType,
                        int racePaddingMinutes, int staggerIntervalSeconds, int finalsRounds, int finalsRoundsCounted) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsRounds,
                finalsRoundsCounted, 0);
    }

    /** A config whose finals are run once. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int bumpSpots,
                        StartType qualifyingStartType, StartType finalsStartType, QualifyingType qualifyingType,
                        int racePaddingMinutes, int staggerIntervalSeconds) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, 0, 0);
    }
}
