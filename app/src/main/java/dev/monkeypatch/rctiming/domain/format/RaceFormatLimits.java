package dev.monkeypatch.rctiming.domain.format;

/**
 * The ranges a race format's own numbers must keep when it is saved, so the API refuses a nonsense format (a
 * heat of 0 minutes, a negative stagger) the same way for every client and not only where a form happens to check it.
 * {@link RaceFormatService#requireValid} calls {@link #check} on every path that takes a format from a client: templates,
 * class overrides and the day plan's class formats. Reading a saved config never goes through here, so formats saved before
 * a limit existed still load. Pure and stateless, so it runs on any thread and in no transaction.
 */
final class RaceFormatLimits {

    /** The longest race or heat a format may set, in minutes: a whole day. */
    static final int MAX_MINUTES = 1440;

    /** The longest pause between stagger calls, in seconds. */
    static final int MAX_STAGGER_SECONDS = 600;

    /** The most cars on one final's grid. */
    static final int MAX_GRID = 64;

    /** The most mains (A, B, C and on) a Shikabane format may run; they are lettered, so 26. */
    static final int MAX_MAINS = 26;

    /** The most laps a Shikabane heat may be set to end after. */
    static final int MAX_HEAT_LAPS = 1000;

    private RaceFormatLimits() {
    }

    /**
     * Refuses a config whose numbers are out of range.
     *
     * @throws IllegalArgumentException (HTTP 400) naming the setting and its range
     */
    static void check(RaceFormatConfig config) {
        switch (config) {
            case TimedRaceConfig t -> {
                within("The race length in minutes", t.durationMinutes(), 1, MAX_MINUTES);
                within("The stagger interval in seconds", t.staggerIntervalSeconds(), 0, MAX_STAGGER_SECONDS);
            }
            case BumpUpConfig b -> {
                within("The heat length in minutes", b.heatDurationMinutes(), 1, MAX_MINUTES);
                within("The stagger interval in seconds", b.staggerIntervalSeconds(), 0, MAX_STAGGER_SECONDS);
                within("The grid size", b.gridSize(), 1, MAX_GRID);
                within("The bump-up places", b.bumpSpots(), 0, b.gridSize());
            }
            case PointsFinalsConfig p -> {
                within("The heat length in minutes", p.heatDurationMinutes(), 1, MAX_MINUTES);
                within("The final length in minutes", p.finalDurationMinutes(), 1, MAX_MINUTES);
                within("The stagger interval in seconds", p.staggerIntervalSeconds(), 0, MAX_STAGGER_SECONDS);
            }
            case ShikabaneConfig s -> {
                within("The heat laps", s.heatLaps(), 0, MAX_HEAT_LAPS);
                // A heat ends after its laps when it has them, otherwise after its minutes
                within("The heat length in minutes", s.heatDurationMinutes(), s.heatLaps() > 0 ? 0 : 1, MAX_MINUTES);
                within("The stagger interval in seconds", s.staggerIntervalSeconds(), 0, MAX_STAGGER_SECONDS);
                within("The number of mains", s.mains(), 0, MAX_MAINS);
                if (s.mains() > 0) {
                    within("The main grid size", s.mainGridSize(), 1, MAX_GRID);
                    within("The promotion places", s.promotionSpots(), 0, s.mainGridSize());
                }
            }
        }
    }

    private static void within(String what, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(what + " must be from " + min + " to " + max);
        }
    }
}
