package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.DayPlanDto;
import dev.monkeypatch.rctiming.api.admin.dto.SaveDayPlanRequest;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.security.AnyOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An event's day plan (#873), under {@code /api/v1/admin/events/{eventId}/day-plan}: the experimental day planner's
 * saved plan. Any official can read it; the race director or an admin saves it, and every save is audited. The
 * screens that use it show only while the experimental day planner switch is on.
 */
@RestController
@RequestMapping("/api/v1/admin/events/{eventId}/day-plan")
@AnyOfficial
public class DayPlanController {

    private final DayPlanService dayPlans;

    public DayPlanController(DayPlanService dayPlans) {
        this.dayPlans = dayPlans;
    }

    /** The plan and what is missing from it. {@code GET}; any official; 404 when there is no such event. */
    @GetMapping
    public DayPlanDto get(@PathVariable Long eventId) {
        return DayPlanDto.from(dayPlans.get(eventId), dayPlans.problems(eventId));
    }

    /**
     * Replaces the plan. {@code PUT}; race director or admin; audited; 400 for a plan that breaks a rule, 404 when
     * there is no such event.
     */
    @Audited("audit_log")
    @PutMapping
    @DirectorOrAdmin
    public DayPlanDto save(@PathVariable Long eventId, @RequestBody @Valid SaveDayPlanRequest request) {
        dayPlans.replace(eventId, request.toSpec());
        return DayPlanDto.from(dayPlans.get(eventId), dayPlans.problems(eventId));
    }
}
