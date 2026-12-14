package dev.monkeypatch.rctiming.timing.dto;

/**
 * Tells the announcer's browser to begin the spoken start countdown, sent by auto run as the start nears.
 *
 * @param type    always {@code "start-countdown"}
 * @param seconds seconds left to the start, never negative
 */
public record StartCountdownCue(String type, long seconds) implements AudioMessage {

    /** A countdown cue with the right {@code type}. */
    public static StartCountdownCue of(long seconds) {
        return new StartCountdownCue("start-countdown", seconds);
    }
}
