package dev.monkeypatch.rctiming.apitoken;

/** What an API token may do on {@code /api/ext/v1} (#750). A token holds any set of these. */
public enum ApiTokenScope {
    /** Read timing, results and state. */
    READ,
    /** Put a message on the display screens. */
    SCREEN_MESSAGE,
    /** Have the announcer say something. */
    AUDIO_ANNOUNCE
}
