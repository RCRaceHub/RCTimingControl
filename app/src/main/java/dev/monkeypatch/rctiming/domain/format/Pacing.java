package dev.monkeypatch.rctiming.domain.format;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * How a format paces its races: the most cars in a heat and the pause between one race finishing and the next
 * starting. {@link BumpUpConfig}, {@link PointsFinalsConfig} and {@link ShikabaneConfig} each carry one as a
 * {@code @JsonUnwrapped} component, so the saved JSON stays flat ({@code maxCarsPerHeat}, {@code qualifyingGapSeconds},
 * {@code finalsGapSeconds} beside the format's own fields) and a config saved before any of them existed still loads.
 * Add a setting that every heat-and-finals format shares here, once, instead of to each record.
 *
 * <p>{@code maxCarsPerHeat} is the most cars in one qualifying or practice heat (#869); 0 or less, as in a config
 * saved before heats had a size, reads {@link RaceFormatConfig#DEFAULT_MAX_CARS_PER_HEAT}.
 * {@code qualifyingGapSeconds} and {@code finalsGapSeconds} are the pause between one race finishing and the next
 * starting in qualifying (and practice) and in the finals, 0 to {@link RaceFormatConfig#MAX_GAP_SECONDS}; null (a
 * config saved without one) reads as {@link RaceFormatConfig#DEFAULT_GAP_SECONDS}. The day planner copies them onto a
 * span's own gap, which auto run and the length estimates use. Built on whichever thread reads or saves a config;
 * immutable.
 *
 * @param maxCarsPerHeat       the most cars in one qualifying or practice heat, at least 1 once built
 * @param qualifyingGapSeconds the pause between races in qualifying and practice, in seconds, never null once built
 * @param finalsGapSeconds     the pause between races in the finals, in seconds, never null once built
 * @param rotateHeats          true when each qualifying round reshuffles the drivers so everyone meets as many
 *                             different rivals as possible (Reedy rotating grid, #953); false (the default, and what a
 *                             config saved without it reads) repeats the same heats every round
 * @param firstsTieBreak       true when round-by-round qualifying breaks a tie on points by the most 1st places,
 *                             then 2nds and so on, then the fastest counting round's laps and time (Reedy heats,
 *                             #954); false keeps the laps-then-quickest-lap tie-break (or BRCA's, where set)
 * @param heatsOnly            true for a class that is decided by its heats alone (Reedy Invitational, #955): the
 *                             generators make no finals for it and the day plan does not ask for a finals span;
 *                             false (the default) is every format that existed before
 * @param jumpStartRule        what a stagger start does with a car that crosses the line before its turn (#1038);
 *                             never null once built, and {@link JumpStartRule#LOSE_EARLY_LAP} for a config saved
 *                             without one
 * @param consecutiveLaps      how many laps in a row the Consecutive Laps qualifying type adds up, 1 to
 *                             {@link RaceFormatConfig#MAX_CONSECUTIVE_LAPS}; a config saved without one (0) reads
 *                             {@link RaceFormatConfig#DEFAULT_CONSECUTIVE_LAPS}, and nothing else reads it
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Pacing(int maxCarsPerHeat, Integer qualifyingGapSeconds, Integer finalsGapSeconds,
                     boolean rotateHeats, boolean firstsTieBreak, boolean heatsOnly,
                     JumpStartRule jumpStartRule, int consecutiveLaps) {

    /** The pacing of a config that sets none: the default heat size and gap. */
    public static final Pacing DEFAULTS = new Pacing(0, null, null, false, false, false, null, 0);

    /** Reads a missing or out-of-range value as its default, so a saved config always has a usable pacing. */
    public Pacing {
        maxCarsPerHeat = maxCarsPerHeat > 0 ? maxCarsPerHeat : RaceFormatConfig.DEFAULT_MAX_CARS_PER_HEAT;
        qualifyingGapSeconds = clampGap(qualifyingGapSeconds);
        finalsGapSeconds = clampGap(finalsGapSeconds);
        jumpStartRule = JumpStartRule.orDefault(jumpStartRule);
        consecutiveLaps = RaceFormatConfig.clampConsecutiveLaps(consecutiveLaps);
    }

    /** A pacing with the default consecutive laps count, which is every format that existed before it. */
    public Pacing(int maxCarsPerHeat, Integer qualifyingGapSeconds, Integer finalsGapSeconds, boolean rotateHeats,
                  boolean firstsTieBreak, boolean heatsOnly, JumpStartRule jumpStartRule) {
        this(maxCarsPerHeat, qualifyingGapSeconds, finalsGapSeconds, rotateHeats, firstsTieBreak, heatsOnly,
                jumpStartRule, 0);
    }

    /** A pacing with the default jump start rule, which is every format that existed before #1038. */
    public Pacing(int maxCarsPerHeat, Integer qualifyingGapSeconds, Integer finalsGapSeconds, boolean rotateHeats,
                  boolean firstsTieBreak, boolean heatsOnly) {
        this(maxCarsPerHeat, qualifyingGapSeconds, finalsGapSeconds, rotateHeats, firstsTieBreak, heatsOnly, null);
    }

    /** A pacing without rotation or the firsts tie-break, which is every format that existed before #953. */
    public Pacing(int maxCarsPerHeat, Integer qualifyingGapSeconds, Integer finalsGapSeconds) {
        this(maxCarsPerHeat, qualifyingGapSeconds, finalsGapSeconds, false, false, false, null);
    }

    /** A gap as saved: null reads as the default, and anything else is kept between 0 and the maximum. */
    private static int clampGap(Integer gapSeconds) {
        return gapSeconds == null
            ? RaceFormatConfig.DEFAULT_GAP_SECONDS
            : Math.max(0, Math.min(RaceFormatConfig.MAX_GAP_SECONDS, gapSeconds));
    }
}
