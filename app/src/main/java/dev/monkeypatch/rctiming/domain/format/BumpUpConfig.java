package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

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
    @JsonUnwrapped Pacing pacing
) implements RaceFormatConfig {

    /** A config saved before heats had a size or a gap reads the default pacing. */
    public BumpUpConfig {
        pacing = pacing == null ? Pacing.DEFAULTS : pacing;
    }

    /** A config with a heat size and the default gaps between races. */
    public BumpUpConfig(int qualifyingHeats, int heatDurationMinutes, int bestHeatsCount, int gridSize, int
                        bumpSpots, StartType qualifyingStartType, StartType finalsStartType, QualifyingType
                        qualifyingType, int racePaddingMinutes, int staggerIntervalSeconds, int finalsRounds,
                        int finalsRoundsCounted, int maxCarsPerHeat) {
        this(qualifyingHeats, heatDurationMinutes, bestHeatsCount, gridSize, bumpSpots, qualifyingStartType,
                finalsStartType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsRounds,
                finalsRoundsCounted, new Pacing(maxCarsPerHeat, null, null));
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
