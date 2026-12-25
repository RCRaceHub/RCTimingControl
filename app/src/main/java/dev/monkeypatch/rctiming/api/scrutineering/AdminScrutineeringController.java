package dev.monkeypatch.rctiming.api.scrutineering;

import dev.monkeypatch.rctiming.api.scrutineering.dto.ScrutineeringItemDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringChecklistService;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The club's scrutineering checklist per racing class (#1156), under {@code /api/v1/admin/scrutineering}. Reads are
 * open to ADMIN, RACE_DIRECTOR and REFEREE; saving a template is ADMIN only and audited. Events keep their own copy,
 * so a save never changes an event that already has one.
 */
@RestController
@RequestMapping("/api/v1/admin/scrutineering")
@RaceControlStaff
public class AdminScrutineeringController {

    private final ScrutineeringChecklistService checklists;

    public AdminScrutineeringController(ScrutineeringChecklistService checklists) {
        this.checklists = checklists;
    }

    /** The template of a racing class. {@code GET}; empty when none is saved. */
    @GetMapping("/classes/{racingClassId}/items")
    public List<ScrutineeringItemDto> template(@PathVariable Long racingClassId) {
        return checklists.template(racingClassId).stream().map(ScrutineeringItemDto::from).toList();
    }

    /** Replaces the template and answers with it as saved. {@code PUT}; ADMIN; 404 for an unknown class. */
    @Audited("audit_log")
    @PutMapping("/classes/{racingClassId}/items")
    @AdminOnly
    public List<ScrutineeringItemDto> saveTemplate(@PathVariable Long racingClassId,
                                                   @Valid @RequestBody List<@Valid ScrutineeringItemDto> items) {
        return checklists.saveTemplate(CurrentOfficial.actor(), racingClassId,
                        items.stream().map(ScrutineeringItemDto::toEntity).toList())
                .stream().map(ScrutineeringItemDto::from).toList();
    }

    /** The BRCA suggestions for the editor's Load suggestions button. {@code GET}; nothing is saved. */
    @GetMapping("/suggestions")
    public List<ScrutineeringItemDto> suggestions() {
        return ScrutineeringChecklistService.brcaSuggestions().stream().map(ScrutineeringItemDto::from).toList();
    }
}
