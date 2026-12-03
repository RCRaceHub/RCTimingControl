package dev.monkeypatch.rctiming.timing.dto;

/**
 * The frame on {@code /topic/race/{raceId}/featured}: the car the streaming overlay should feature in its lower third
 * (#533, #969).
 *
 * @param raceId  the race
 * @param entryId the entry to show
 * @param source  {@code director} for the race director's pick, {@code battle} for a car chosen from a close battle;
 *                an overlay set to show only one kind ignores the other
 * @param holdMs  how long to keep it on screen, in milliseconds
 */
public record FeaturedDriverDto(long raceId, long entryId, String source, long holdMs) {
}
