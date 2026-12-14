package dev.monkeypatch.rctiming.timing.dto;

/**
 * Anything sent on {@code /topic/race/{raceId}/audio}. Every shape carries a {@code type}, and a client switches on it.
 * The shapes are {@code AnnouncerCue} (spoken calls and horns), {@code RunningOrderAnnouncement},
 * {@link StartCountdownCue} and {@link AutoRunTextCue}. Each serialises as its fields, with no wrapper, so the
 * announcer's browser reads exactly what it always has.
 */
public interface AudioMessage {

    /** The message's discriminator, for example {@code start-countdown}. */
    String type();
}
