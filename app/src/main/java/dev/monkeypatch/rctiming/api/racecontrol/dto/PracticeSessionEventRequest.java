package dev.monkeypatch.rctiming.api.racecontrol.dto;

/**
 * The body of {@code PUT /api/v1/practice-sessions/{id}/event}.
 *
 * @param eventId the event whose entries name the session's cars, or null for none
 */
public record PracticeSessionEventRequest(Long eventId) {}
