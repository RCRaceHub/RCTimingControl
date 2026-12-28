package dev.monkeypatch.rctiming.screens;

/**
 * Who has what on a screen, the one rule the automatic screen hooks share so they never fight. In order of strength:
 * an official's own page or message (never replaced by a hook), then a finished heat's results, then the sponsors page.
 * A hook may put its page on a screen only when {@code free} says the screen holds nothing stronger. Pure, so the hooks
 * can call it from their own threads.
 */
final class ScreenOccupancy {

    /** The path of the Sponsors board, which marks a temporary page as the sponsors hook's. */
    static final String SPONSORS_PATH = "/boards/sponsors";

    private ScreenOccupancy() {
    }

    /** True when the screen is reachable and has reported its status. */
    static boolean online(ScreenState state) {
        return state.connection() == ScreenState.Connection.ONLINE && state.status() != null;
    }

    /**
     * True when the temporary page is the one the sponsors hook put up (the Sponsors board with its {@code auto=1}
     * mark); an official's own Sponsors page has a plain address and counts as theirs.
     */
    static boolean isSponsorsPage(String url) {
        return url != null && url.contains(SPONSORS_PATH + "?") && url.contains("&auto=1");
    }

    /** The screen is idle: reachable, no temporary page and no message. Where the sponsors page may go. */
    static boolean freeForSponsors(ScreenState state) {
        return online(state) && state.status().override() == null && state.status().message() == null;
    }

    /** Heat results may go where the screen is idle or already shows the sponsors page, which they outrank. */
    static boolean freeForResults(ScreenState state) {
        return online(state) && state.status().message() == null
                && (state.status().override() == null || isSponsorsPage(state.status().override().url()));
    }
}
