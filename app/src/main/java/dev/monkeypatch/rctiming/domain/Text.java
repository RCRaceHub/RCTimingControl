package dev.monkeypatch.rctiming.domain;

/**
 * The small rules for text a person typed or a file held, in one place so every service trims and checks it the
 * same way: a blank value is no value, and a name has a length limit. Names are compared with {@link Names}.
 */
public final class Text {

    private Text() {
    }

    /** The text without outer spaces, or null when it is null or blank. */
    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /**
     * A required name without outer spaces.
     *
     * @param name    what was typed, possibly null
     * @param maxLength the longest name allowed, in characters
     * @param message what to tell the person when the name is blank or too long
     * @throws IllegalArgumentException (400) with {@code message} if the name is blank or over {@code maxLength}
     */
    public static String requireName(String name, int maxLength, String message) {
        String clean = name == null ? "" : name.strip();
        if (clean.isEmpty() || clean.length() > maxLength) {
            throw new IllegalArgumentException(message);
        }
        return clean;
    }
}
