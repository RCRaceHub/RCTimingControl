package dev.monkeypatch.rctiming.api.pub.dto;

import dev.monkeypatch.rctiming.query.event.EventScheduleQuery;

import java.time.LocalDate;

/**
 * A meeting in the public data API (#1051).
 *
 * @param status         the meeting's lifecycle status; never {@code DRAFT}, which the API does not show
 * @param championshipId the first championship the meeting counts towards, or null when it is not linked to one
 */
public record PublicEventDto(long id, String name, LocalDate eventDate, String status, Long championshipId) {

    public static PublicEventDto from(EventScheduleQuery.PublicEvent event) {
        return new PublicEventDto(event.id(), event.name(), event.eventDate(), event.status(),
                event.championshipId());
    }
}
