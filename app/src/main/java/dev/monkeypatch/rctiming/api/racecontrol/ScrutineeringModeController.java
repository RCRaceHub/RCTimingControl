package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.ScrutineeringModeDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.event.EventService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Whether an event collects scrutineering checks, and whether an unchecked driver holds the start (#1156). Under
 * {@code /api/v1/race-control/events/{eventId}/scrutineering-mode}. Any official can read it; changing it needs
 * RACE_DIRECTOR or ADMIN.
 */
@RestController
@RequestMapping("/api/v1/race-control")
@RaceControlStaff
public class ScrutineeringModeController {

    private final EventService eventService;

    public ScrutineeringModeController(EventService eventService) {
        this.eventService = eventService;
    }

    /** The event's setting. {@code GET}; 404 if the event does not exist. */
    @GetMapping("/events/{eventId}/scrutineering-mode")
    public ScrutineeringModeDto get(@PathVariable long eventId) {
        return new ScrutineeringModeDto(eventService.findByIdOrThrow(eventId).getScrutineeringMode());
    }

    /**
     * Changes the setting and answers with the one now in force. {@code PUT}; RACE_DIRECTOR or ADMIN; 404 if the
     * event does not exist, 400 for a value that is not one of the three. Audited only when it changes.
     */
    @Audited("audit_log")
    @PutMapping("/events/{eventId}/scrutineering-mode")
    @DirectorOrAdmin
    public ScrutineeringModeDto update(@PathVariable long eventId,
                                       @Valid @RequestBody ScrutineeringModeDto request) {
        return new ScrutineeringModeDto(
                eventService.setScrutineeringMode(CurrentOfficial.actor(), eventId, request.mode()));
    }
}
