package dev.monkeypatch.rctiming.timing.voice;

/**
 * Turns times and places into words a text-to-speech voice reads naturally, for the driver voice cues. Pure; no state.
 */
final class SpokenNumbers {

    private static final String[] ORDINALS = {"zeroth", "first", "second", "third", "fourth", "fifth", "sixth",
            "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth"};

    private SpokenNumbers() {
    }

    /**
     * A duration as spoken seconds to a tenth, for example 12 300 ms becomes {@code "12 point 3"}, 800 ms
     * {@code "point 8"} and 72 340 ms {@code "1 minute 12 point 3"}. Rounded to the nearest tenth. Digits are left as
     * digits because the voice says them well and it keeps the text short.
     *
     * @param ms a duration in milliseconds, not negative
     */
    static String duration(long ms) {
        long tenths = Math.round(Math.max(0, ms) / 100.0);
        long minutes = tenths / 600;
        long seconds = (tenths % 600) / 10;
        long tenth = tenths % 10;
        StringBuilder text = new StringBuilder();
        if (minutes > 0) {
            text.append(minutes).append(minutes == 1 ? " minute " : " minutes ");
        }
        if (seconds > 0 || minutes > 0) {
            text.append(seconds).append(" point ").append(tenth);
        } else {
            text.append("point ").append(tenth);
        }
        return text.toString();
    }

    /** A 1-based place as a word, for example 3 becomes {@code "third"}; past twelfth it is the number with a suffix. */
    static String place(int position) {
        if (position >= 1 && position < ORDINALS.length) {
            return ORDINALS[position];
        }
        int lastTwo = position % 100;
        String suffix = (lastTwo >= 11 && lastTwo <= 13) ? "th" : switch (position % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
        return position + suffix;
    }
}
