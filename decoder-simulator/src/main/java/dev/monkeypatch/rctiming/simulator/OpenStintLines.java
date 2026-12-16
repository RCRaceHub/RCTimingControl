package dev.monkeypatch.rctiming.simulator;

import java.util.Locale;

/** The text messages of an OpenStint decoder, as its protocol page lays them out (space separated). */
final class OpenStintLines {

    private OpenStintLines() {
    }

    /**
     * A passing ({@code P}) from an OpenStint transponder.
     *
     * @param timestampMs the decoder's steady clock in ms since its process started
     */
    static String passing(long timestampMs, String transponderId) {
        return String.format(Locale.ROOT, "P %d OPN %s -3.50 64 89113 12.4", timestampMs, transponderId);
    }

    /** A status ({@code S}) with a healthy reading. */
    static String status(long timestampMs) {
        return String.format(Locale.ROOT, "S %d -41.02 5.08 80 76 1.50", timestampMs);
    }
}
