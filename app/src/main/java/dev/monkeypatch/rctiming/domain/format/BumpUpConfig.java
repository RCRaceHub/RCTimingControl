package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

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
 * <p>{@code qualifyingHeats} is the round generator's starting number of qualifying rounds in the browser form, which
 * the official can change; the backend does not read it. {@code gridSize} and {@code bumpSpots} lay out the finals
 * ({@code AutoFinalsSeedingService}); {@code bestHeatsCount} is read by qualifying scoring.
 *
 * <p>{@code qualifyingGapSeconds} and {@code finalsGapSeconds} are the pause between one race finishing and the
 * next starting in qualifying (and practice) and in the finals, 0 to 3600; null (a config saved without one) reads as
 * {@link RaceFormatConfig#DEFAULT_GAP_SECONDS}. The day planner copies them onto a span's own gap, which auto run and
 * the length estimates use.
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
    int maxCarsPerHeat,
    Integer qualifyingGapSeconds,
    Integer finalsGapSeconds
) implements RaceFormatConfig {

    /** A config saved before heats had a size or a gap reads the defaults for them. */
    public BumpUpConfig {
        maxCarsPerHeat = maxCarsPerHeat > 0 ? maxCarsPerHeat : DEFAULT_MAX_CARS_PER_HEAT;
        qualifyingGapSeconds = RaceFormatConfig.clampGap(qualifyingGapSeconds);
        finalsGapSeconds = RaceFormatConfig.clampGap(finalsGapSeconds);
    }

    /** A config without a gap between races: it takes {@link RaceFormatConfig#DEFAULT_GAP_SECONDS}. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int
                        bumpSpots, StartType qualifyingStartType, StartType finalsStartType, QualifyingType
                        qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds, int finalsRounds,
                        int finalsRoundsCounted, int maxCarsPerHeat) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsRounds,
                finalsRoundsCounted, maxCarsPerHeat, null, null);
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
