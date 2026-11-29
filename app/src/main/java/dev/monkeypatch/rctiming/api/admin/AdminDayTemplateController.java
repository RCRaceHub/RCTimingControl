package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.AppliedDayTemplateDto;
import dev.monkeypatch.rctiming.api.admin.dto.ApplyDayTemplateRequest;
import dev.monkeypatch.rctiming.api.admin.dto.DayTemplateDto;
import dev.monkeypatch.rctiming.api.admin.dto.PlaceDayTemplateClassesRequest;
import dev.monkeypatch.rctiming.api.admin.dto.PlacedDayTemplateClassesDto;
import dev.monkeypatch.rctiming.api.admin.dto.SaveDayTemplateRequest;
import dev.monkeypatch.rctiming.api.admin.dto.UpdateDayTemplateRequest;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateService;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Day templates under {@code /api/v1/admin/day-templates} (#871): the club's saved day plans. Reads are open to
 * ADMIN, RACE_DIRECTOR and REFEREE; saving a plan as a template, applying one to an event and renaming are for a race
 * director or admin; deleting is admin only. Every change is audited. The day planner that uses these is an
 * experimental feature (#886), and the endpoints work with no RaceHub.
 */
@RestController
@RequestMapping("/api/v1/admin/day-templates")
@RaceControlStaff
public class AdminDayTemplateController {

    private final DayTemplateService service;

    public AdminDayTemplateController(DayTemplateService service) {
        this.service = service;
    }

    /** Every template, by name, without its plan. {@code GET}. */
    @GetMapping
    public List<DayTemplateDto> list() {
        return service.findAll().stream().map(DayTemplateDto::summary).toList();
    }

    /** One template with its whole plan. {@code GET /{id}}; 404 if it does not exist. */
    @GetMapping("/{id}")
    public DayTemplateDto get(@PathVariable Long id) {
        return DayTemplateDto.detail(service.findById(id));
    }

    /**
     * Saves an event's day plan as a new template. {@code POST}; director or admin; 201; 400 for a bad name or an event
     * with no plan; 404 for an unknown event; 409 when the name is taken and {@code replaceExisting} is not set.
     * Audited.
     */
    @Audited("audit_log")
    @PostMapping
    @DirectorOrAdmin
    @ResponseStatus(HttpStatus.CREATED)
    public DayTemplateDto save(@RequestBody @Valid SaveDayTemplateRequest request) {
        return DayTemplateDto.detail(service.saveFromEvent(CurrentOfficial.actor(), request.eventId(),
                request.name(), request.description(), Boolean.TRUE.equals(request.replaceExisting())));
    }

    /** Renames a template. {@code PUT /{id}}; director or admin; 404 if unknown; 409 when the name is taken. Audited. */
    @Audited("audit_log")
    @PutMapping("/{id}")
    @DirectorOrAdmin
    public DayTemplateDto update(@PathVariable Long id, @RequestBody @Valid UpdateDayTemplateRequest request) {
        return DayTemplateDto.detail(service.update(CurrentOfficial.actor(), id, request.name(), request.description()));
    }

    /** Deletes a template. {@code DELETE /{id}}; ADMIN; 204; 404 if unknown. Audited. */
    @Audited("audit_log")
    @DeleteMapping("/{id}")
    @AdminOnly
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(CurrentOfficial.actor(), id);
    }

    /**
     * Replaces an event's day plan with a copy of the template. {@code POST /{id}/apply}; director or admin; 404 for an
     * unknown template or event; 409 when {@code onlyIfEmpty} is set and the event has a plan. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/{id}/apply")
    @DirectorOrAdmin
    public AppliedDayTemplateDto apply(@PathVariable Long id, @RequestBody @Valid ApplyDayTemplateRequest request) {
        return AppliedDayTemplateDto.from(service.apply(CurrentOfficial.actor(), request.eventId(), id, Boolean.TRUE.equals(request.onlyIfEmpty())));
    }

    /**
     * Puts the event's classes that no plan group holds into the plan groups the template gives them.
     * {@code POST /{id}/place-classes}; director or admin; 404 for an unknown template or event. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/{id}/place-classes")
    @DirectorOrAdmin
    public PlacedDayTemplateClassesDto placeClasses(@PathVariable Long id,
                                                    @RequestBody @Valid PlaceDayTemplateClassesRequest request) {
        return PlacedDayTemplateClassesDto.from(service.placeNewClasses(CurrentOfficial.actor(), request.eventId(), id));
    }
}
