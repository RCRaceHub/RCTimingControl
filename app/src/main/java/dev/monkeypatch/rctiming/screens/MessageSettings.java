package dev.monkeypatch.rctiming.screens;

import java.util.List;

/**
 * Everything race control saves about messages on the screens (#716), kept as one JSON document: the preset messages
 * offered on the Screens page and the opt-in hooks into the event flow. Read and written by {@link
 * MessageSettingsService}; a club that has saved nothing gets {@link #defaults()}.
 *
 * @param presets the saved messages, in the order shown
 * @param hooks   what RCTC sends by itself as the event moves on
 */
public record MessageSettings(List<Preset> presets, Hooks hooks) {

    /** A named message an official sends with one click. */
    public record Preset(String name, ScreenMessage message) {
    }

    /**
     * The event-flow hooks, both off unless an official switches them on (they go to every screen).
     *
     * @param holdAfterQualifying put up {@code holdMessage} when the last qualifying heat of an event finishes
     * @param announceFinals      when the finals line-ups are confirmed, push {@code finalsPlaylistId} (when set) and
     *                            then put up {@code finalsMessage}
     * @param finalsPlaylistId    the saved playlist for the finals boards, or null to announce without pushing
     * @param heatResults         showing a finished heat's results (see {@link HeatResults}); null in a document saved
     *                            before it existed, which reads as the defaults (off)
     * @param sponsors            showing the sponsors page when racing is quiet (see {@link Sponsors}); null in a
     *                            document saved before it existed, which reads as the defaults (off)
     */
    public record Hooks(boolean holdAfterQualifying, ScreenMessage holdMessage, boolean announceFinals,
                        Long finalsPlaylistId, ScreenMessage finalsMessage, HeatResults heatResults,
                        Sponsors sponsors) {

        /** A hook set from before the sponsors hook existed: it is off. */
        public Hooks(boolean holdAfterQualifying, ScreenMessage holdMessage, boolean announceFinals,
                     Long finalsPlaylistId, ScreenMessage finalsMessage, HeatResults heatResults) {
            this(holdAfterQualifying, holdMessage, announceFinals, finalsPlaylistId, finalsMessage, heatResults, null);
        }

        /** A hook set from before the heat results hook existed: it is off. */
        public Hooks(boolean holdAfterQualifying, ScreenMessage holdMessage, boolean announceFinals,
                     Long finalsPlaylistId, ScreenMessage finalsMessage) {
            this(holdAfterQualifying, holdMessage, announceFinals, finalsPlaylistId, finalsMessage, null, null);
        }

        public Hooks {
            heatResults = heatResults == null ? HeatResults.defaults() : heatResults;
            sponsors = sponsors == null ? Sponsors.defaults() : sponsors;
        }
    }

    /**
     * Show the Sponsors board on the screens when racing is quiet (screen sponsors, off until switched on). It goes up
     * when racing is held, before the first heat or after the last heat of the day, or when the next heat is more than
     * {@code gapMinutes} away (that one needs auto run), and comes down {@code beforeNextMinutes} before the next heat
     * is due or when a heat is called to the grid. It never replaces an official's page or message, and heat results
     * replace it.
     *
     * @param enabled           the hook is on
     * @param whenHeld          racing held (auto run holding, such as between qualifying and finals) is quiet
     * @param dayEnds           before the first heat and after the last heat of the event on track is quiet
     * @param longGap           a wait of more than {@code gapMinutes} for the next heat is quiet (needs auto run)
     * @param gapMinutes        how long a wait must be to count as a long gap, 1 to 120
     * @param secondsEach       how long each logo stays up, 2 to 60
     * @param grid              show six logos at a time instead of one
     * @param beforeNextMinutes minutes before the next heat is due that it comes down, 0 to 60
     * @param screenIds         the screens that get it; empty means every screen
     */
    public record Sponsors(boolean enabled, boolean whenHeld, boolean dayEnds, boolean longGap, int gapMinutes,
                           int secondsEach, boolean grid, int beforeNextMinutes, List<Long> screenIds) {

        public Sponsors {
            screenIds = screenIds == null ? List.of() : List.copyOf(screenIds);
        }

        /** Off, all three triggers ticked, a gap of 5 minutes, 8 seconds a logo, one at a time, down 1 minute before. */
        public static Sponsors defaults() {
            return new Sponsors(false, true, true, true, 5, 8, false, 1, List.of());
        }
    }

    /**
     * Show the Results board on the screens when a heat finishes, then take it down (screen heat results, off until
     * switched on). It comes down at the first of: {@code beforeNextMinutes} before the next heat is due (needs auto
     * run, which knows when that is), the next heat being called to the grid, or {@code maxMinutes}; the screen itself
     * enforces the last, so the page leaves even if this app stops.
     *
     * @param enabled           the hook is on
     * @param qualifying        a finished qualifying heat triggers it (a practice heat never does)
     * @param finals            a finished final triggers it
     * @param pauseSeconds      how long after the flag before the page goes up, 0 to 60
     * @param beforeNextMinutes minutes before the next heat is due that it comes down, 0 to 60 (0 waits for the grid call)
     * @param maxMinutes        the longest it stays up, 1 to 60
     * @param screenIds         the screens that get it; empty means every screen
     */
    public record HeatResults(boolean enabled, boolean qualifying, boolean finals, int pauseSeconds,
                              int beforeNextMinutes, int maxMinutes, List<Long> screenIds) {

        public HeatResults {
            screenIds = screenIds == null ? List.of() : List.copyOf(screenIds);
        }

        /** Off, both kinds of heat ticked, 5 seconds, 2 minutes before the next heat, 5 minutes at most, all screens. */
        public static HeatResults defaults() {
            return new HeatResults(false, true, true, 5, 2, 5, List.of());
        }
    }

    /** The presets a new club starts with, and both hooks off. */
    public static MessageSettings defaults() {
        return new MessageSettings(List.of(
                new Preset("Finals being calculated",
                        new ScreenMessage("Finals being calculated", "Lists will be up shortly", "hold", "info", null)),
                new Preset("Short break",
                        new ScreenMessage("Short break", "Racing resumes soon", "hold", "info", null)),
                new Preset("Track maintenance",
                        new ScreenMessage("Track maintenance", "Please stay clear of the track", "hold", "warning", null)),
                new Preset("Finals lists are up",
                        new ScreenMessage("Finals lists are up", null, "announce", "info", 30)),
                new Preset("All drivers to the rostrum",
                        new ScreenMessage("Race control: all drivers to the rostrum", null, "announce", "urgent", 60))),
                defaultHooks());
    }

    private static Hooks defaultHooks() {
        return new Hooks(false,
                new ScreenMessage("Finals being calculated", "Lists will be up shortly", "hold", "info", null),
                false, null, new ScreenMessage("Finals lists are up", null, "announce", "info", 30));
    }
}
