package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.domain.sponsor.OverlayThemeSponsor;
import dev.monkeypatch.rctiming.domain.sponsor.OverlayThemeSponsorService;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An overlay theme's sponsors under {@code /api/v1/admin/overlay-themes/{themeId}/sponsors}. The routes, access rules and
 * errors are those of {@link AbstractSponsorController}; {@code ownerId} in the path is the id of the
 * theme.
 */
@RestController
@RequestMapping("/api/v1/admin/overlay-themes/{ownerId}/sponsors")
@RaceControlStaff
public class AdminOverlayThemeSponsorController extends AbstractSponsorController<OverlayThemeSponsor> {

    public AdminOverlayThemeSponsorController(OverlayThemeSponsorService service) {
        super(service);
    }
}
