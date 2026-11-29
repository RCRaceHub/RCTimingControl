package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.ExperimentalSettingsDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.AnyOfficial;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The experimental feature switches (#886), under {@code /api/v1/admin/experimental}. Any signed-in official can read
 * them, because the menu and pages need to know what to show; only an ADMIN can change them, and every change is
 * audited. With every switch off, RCTC behaves as it did before the experiments.
 */
@RestController
@RequestMapping("/api/v1/admin/experimental")
@AnyOfficial
public class AdminExperimentalController {

    private final ExperimentalSettingsService settings;

    public AdminExperimentalController(ExperimentalSettingsService settings) {
        this.settings = settings;
    }

    /** The switches. {@code GET /api/v1/admin/experimental}; any official. */
    @GetMapping
    public ExperimentalSettingsDto get() {
        return ExperimentalSettingsDto.from(settings.get());
    }

    /** Saves the switches. {@code PUT /api/v1/admin/experimental}; ADMIN only. Audited. */
    @Audited("audit_log")
    @PutMapping
    @AdminOnly
    public ExperimentalSettingsDto save(@RequestBody @Valid ExperimentalSettingsDto request) {
        return ExperimentalSettingsDto.from(settings.save(CurrentOfficial.actor(), request.toSettings()));
    }
}
