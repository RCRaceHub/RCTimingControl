package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A single timed race: it runs for {@code durationMinutes} and starts with {@code startType}.
 * {@code finalsStartType} is the start of a final round; when it is null (older saved configs) finals use
 * {@code startType} too.
 *
 * <p>Durations are in minutes. {@code racePaddingMinutes} is kept so saved configs still load and is not
 * read (the gap between races is the event's auto run gap). {@code staggerIntervalSeconds} is the seconds between
 * car number calls in a stagger start and {@code qualifyingType} is how qualifying is ranked (see
 * {@link QualifyingType}). {@code jumpStartRule} is what a stagger start does with a car that crosses early (see
 * {@link JumpStartRule}); null reads as the default. {@code consecutiveLaps} is how many laps in a row the Consecutive
 * Laps qualifying type adds up (see {@link Pacing}). Unknown JSON properties are ignored, so older saved configs still load.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TimedRaceConfig(
    int durationMinutes,
    StartType startType,
    QualifyingType qualifyingType,
    int racePaddingMinutes,
    int staggerIntervalSeconds,
    StartType finalsStartType,
    JumpStartRule jumpStartRule,
    int consecutiveLaps
) implements RaceFormatConfig {

    /**
     * A config saved before #1038 has no jump start rule and reads the default, and one saved before the Consecutive
     * Laps count existed reads {@link RaceFormatConfig#DEFAULT_CONSECUTIVE_LAPS}.
     */
    public TimedRaceConfig {
        jumpStartRule = JumpStartRule.orDefault(jumpStartRule);
        consecutiveLaps = RaceFormatConfig.clampConsecutiveLaps(consecutiveLaps);
    }

    /** A config with a jump start rule and the default consecutive laps count. */
    public TimedRaceConfig(int durationMinutes, StartType startType, QualifyingType qualifyingType,
                           int racePaddingMinutes, int staggerIntervalSeconds, StartType finalsStartType,
                           JumpStartRule jumpStartRule) {
        this(durationMinutes, startType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsStartType,
                jumpStartRule, 0);
    }

    /** A config with a separate finals start and the default jump start rule. */
    public TimedRaceConfig(int durationMinutes, StartType startType, QualifyingType qualifyingType,
                           int racePaddingMinutes, int staggerIntervalSeconds, StartType finalsStartType) {
        this(durationMinutes, startType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, finalsStartType,
                null, 0);
    }

    /** A config with no separate finals start: finals use {@code startType}. */
    public TimedRaceConfig(int durationMinutes, StartType startType, QualifyingType qualifyingType,
                           int racePaddingMinutes, int staggerIntervalSeconds) {
        this(durationMinutes, startType, qualifyingType, racePaddingMinutes, staggerIntervalSeconds, null);
    }
}
