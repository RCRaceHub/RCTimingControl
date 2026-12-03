package dev.monkeypatch.rctiming.domain.format;

import java.util.List;

/**
 * The settings a new race format of each type starts with, so every client (the admin forms, the setup wizard, the day
 * planner) begins from the same numbers and a client built only on the API does not have to know them. Served by
 * {@code GET /api/v1/admin/formats/defaults}. Pure and stateless; each call builds fresh immutable records, so it
 * runs on any thread and in no transaction. Every default sits inside the ranges {@link RaceFormatLimits} allows.
 */
public final class RaceFormatDefaults {

    private RaceFormatDefaults() {
    }

    /** One default config for each format type, in the order the screens offer them. */
    public static List<RaceFormatConfig> all() {
        return List.of(timed(), pointsFinals(), bumpUp(), shikabane());
    }

    /** A new timed race: 5 minutes, staggered start, round by round qualifying. */
    public static TimedRaceConfig timed() {
        return new TimedRaceConfig(5, StartType.STAGGER, QualifyingType.ROUND_BY_ROUND, 2, 5, StartType.GRID);
    }

    /** A new bump-up format: 3 heats of 5 minutes, a grid of 10 with 3 bump places, one round of finals. */
    public static BumpUpConfig bumpUp() {
        return new BumpUpConfig(3, 5, 2, 10, 3, StartType.STAGGER, StartType.GRID, QualifyingType.ROUND_BY_ROUND,
                2, 5, 1, 0, Pacing.DEFAULTS);
    }

    /** A new points-finals format: 3 heats of 5 minutes then 3 finals of 5 minutes. */
    public static PointsFinalsConfig pointsFinals() {
        return new PointsFinalsConfig(3, 3, 5, 5, StartType.STAGGER, StartType.GRID, QualifyingType.ROUND_BY_ROUND,
                2, 5);
    }

    /** A new Shikabane format: heats of 5 minutes, no mains, a main grid of 8 and one promotion place. */
    public static ShikabaneConfig shikabane() {
        return new ShikabaneConfig(5, StartType.GRID, 5, 3, 1, 0, 0, 8, 1, false, StartType.GRID);
    }
}
