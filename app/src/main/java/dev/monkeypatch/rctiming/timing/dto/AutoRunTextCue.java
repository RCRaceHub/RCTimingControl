package dev.monkeypatch.rctiming.timing.dto;

/**
 * A line auto run has the announcer's browser speak: a hold waiting for the official, or a warning that the next
 * race is near.
 *
 * @param type {@code auto-run-held} or {@code next-race-warning}
 * @param text the words to say
 */
public record AutoRunTextCue(String type, String text) implements AudioMessage {

    /** Auto run is holding and an official must act. */
    public static AutoRunTextCue held(String text) {
        return new AutoRunTextCue("auto-run-held", text);
    }

    /** The next race starts soon. */
    public static AutoRunTextCue nextRaceWarning(String text) {
        return new AutoRunTextCue("next-race-warning", text);
    }
}
