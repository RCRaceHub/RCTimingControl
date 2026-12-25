package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * The settings of a race format, one of four kinds chosen by the JSON {@code type} discriminator: {@code TIMED}
 * ({@link TimedRaceConfig}), {@code BUMP_UP} ({@link BumpUpConfig}), {@code POINTS_FINALS} ({@link
 * PointsFinalsConfig}) or {@code SHIKABANE} ({@link ShikabaneConfig}). The hierarchy is sealed so code that handles a config can switch over it exhaustively, and a
 * config is validated by whether Jackson can read it as one of them. Stored as JSON text on templates and on event
 * classes (see {@link RaceFormatConfigConverter}), and exported and imported by {@link RaceFormatCodec} (FORMAT-14).
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = TimedRaceConfig.class,    name = "TIMED"),
    @JsonSubTypes.Type(value = BumpUpConfig.class,       name = "BUMP_UP"),
    @JsonSubTypes.Type(value = PointsFinalsConfig.class, name = "POINTS_FINALS"),
    @JsonSubTypes.Type(value = ShikabaneConfig.class,    name = "SHIKABANE")
})
public sealed interface RaceFormatConfig
    permits TimedRaceConfig, BumpUpConfig, PointsFinalsConfig, ShikabaneConfig {

    /** The most cars in a heat a format starts with, and the number a saved config without one reads as. */
    int DEFAULT_MAX_CARS_PER_HEAT = 6;

    /** The pause between one race finishing and the next starting, in seconds, that a format starts with. */
    int DEFAULT_GAP_SECONDS = 120;

    /** The longest gap a format may set, in seconds. */
    int MAX_GAP_SECONDS = 3600;

    /** The laps in a row the Consecutive Laps qualifying type adds up when a format sets none. */
    int DEFAULT_CONSECUTIVE_LAPS = 3;

    /** The most laps in a row a format may ask Consecutive Laps qualifying to add up. */
    int MAX_CONSECUTIVE_LAPS = 20;

    /** A saved count read safely: 0 or less (none saved) is the default, and more than the maximum is the maximum. */
    static int clampConsecutiveLaps(int laps) {
        return laps <= 0 ? DEFAULT_CONSECUTIVE_LAPS : Math.min(MAX_CONSECUTIVE_LAPS, laps);
    }

    /** The format's heat size and gaps between races; a timed format, which is one race, answers the defaults. */
    default Pacing pacing() {
        return Pacing.DEFAULTS;
    }

    /**
     * The most cars in one qualifying or practice heat (#869). The round generator and the planner's length estimate
     * start from it; a timed format, which is one race, answers the default and nothing reads it.
     */
    default int maxCarsPerHeat() {
        return pacing().maxCarsPerHeat();
    }

    /**
     * Whether qualifying rounds reshuffle the heats so everyone meets everyone (#953). The generators then plan every
     * round up front with {@code RotatingHeats}, and a finished heat no longer sets the next round's grid.
     */
    default boolean rotateHeats() {
        return pacing().rotateHeats();
    }

    /** Whether a tie on qualifying points goes to the most 1sts, 2nds and so on (#954); see {@link Pacing}. */
    default boolean firstsTieBreak() {
        return pacing().firstsTieBreak();
    }

    /** Whether the class is decided by its heats alone and has no finals (#955); see {@link Pacing}. */
    default boolean heatsOnly() {
        return pacing().heatsOnly();
    }

    /** What a stagger start does with a car that crosses the line early (#1038); see {@link JumpStartRule}. */
    default JumpStartRule jumpStartRule() {
        return pacing().jumpStartRule();
    }

    /**
     * How many laps in a row the Consecutive Laps qualifying type adds up, within one heat; see {@link Pacing}. Only
     * that qualifying type reads it.
     */
    default int consecutiveLaps() {
        return pacing().consecutiveLaps();
    }

    /** The pause between races in qualifying and practice, in seconds. */
    default int qualifyingGapSeconds() {
        return pacing().qualifyingGapSeconds();
    }

    /** The pause between races in the finals, in seconds. */
    default int finalsGapSeconds() {
        return pacing().finalsGapSeconds();
    }
}
