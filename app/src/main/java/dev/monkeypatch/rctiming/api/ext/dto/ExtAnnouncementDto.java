package dev.monkeypatch.rctiming.api.ext.dto;

/** An announcement that was sent to the race's announcer (#750); {@code id} is the id of the call. */
public record ExtAnnouncementDto(String id, long raceId) {
}
