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
        // After the id: rssi dB (-3 is full scale), hits, pass duration in microseconds, MER dB

        return String.format(Locale.ROOT, "P %d OPN %s -3.50 64 89113 12.4", timestampMs, transponderId);
    }

    /** A status ({@code S}) with a healthy reading. */
    static String status(long timestampMs) {
        // noise dBFS, DC offset, frames received, frames processed, jitter p95 ms

        return String.format(Locale.ROOT, "S %d -41.02 5.08 80 76 1.50", timestampMs);
    }
}
