package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.domain.sponsor.EventSponsor;
import dev.monkeypatch.rctiming.domain.sponsor.EventSponsorService;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An event's sponsors under {@code /api/v1/admin/events/{id}/sponsors} (#518).
 * Routes, access rules and errors are those of {@link AbstractSponsorController}; {@code ownerId} in the
 * mapping is the event id.
 */
@RestController
@RequestMapping("/api/v1/admin/events/{ownerId}/sponsors")
@RaceControlStaff
public class AdminEventSponsorController extends AbstractSponsorController<EventSponsor> {

    public AdminEventSponsorController(EventSponsorService service) {
        super(service);
    }
}
