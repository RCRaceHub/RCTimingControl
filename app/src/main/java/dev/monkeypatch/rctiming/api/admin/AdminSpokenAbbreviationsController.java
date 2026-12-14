package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.SpokenAbbreviationDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.speech.SpokenAbbreviationsService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The club's spoken abbreviations (AUDIO-29), under {@code /api/v1/admin/audio/abbreviations}. RACE_DIRECTOR or ADMIN;
 * every change is audited. A bad entry is a 400 from the service.
 */
@RestController
@RequestMapping("/api/v1/admin/audio/abbreviations")
@DirectorOrAdmin
public class AdminSpokenAbbreviationsController {

    private final SpokenAbbreviationsService service;

    public AdminSpokenAbbreviationsController(SpokenAbbreviationsService service) {
        this.service = service;
    }

    /** The list in use: the club's, or the built-in one. {@code GET}. */
    @GetMapping
    public List<SpokenAbbreviationDto> list() {
        return service.list().stream().map(SpokenAbbreviationDto::from).toList();
    }

    /** Replaces the list; the answer is what was saved. {@code PUT}; 400 for a blank half or a text over 60 characters. */
    @Audited("audit_log")
    @PutMapping
    public List<SpokenAbbreviationDto> save(@RequestBody List<SpokenAbbreviationDto> entries) {
        return service.save(CurrentOfficial.actor(), entries.stream().map(SpokenAbbreviationDto::toEntry).toList())
                .stream().map(SpokenAbbreviationDto::from).toList();
    }

    /** Goes back to the built-in list and returns it. {@code DELETE}. */
    @Audited("audit_log")
    @DeleteMapping
    public List<SpokenAbbreviationDto> reset() {
        return service.reset(CurrentOfficial.actor()).stream().map(SpokenAbbreviationDto::from).toList();
    }
}
