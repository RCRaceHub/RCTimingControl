package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.DayProgressDto;
import dev.monkeypatch.rctiming.api.racecontrol.dto.SkipSpanResponse;
import dev.monkeypatch.rctiming.domain.dayplan.DayProgressService;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.racecontrol.RaceControlService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where the day is against its plan (#882): {@code GET /api/v1/race-control/events/{eventId}/day-progress}, for
 * the banner at the top of race control. Read only, for the RACE_DIRECTOR, REFEREE or ADMIN role; 404 for an unknown
 * event. Answers {@code planned: false} while the experimental day planner switch is off or the event has no plan.
 */
@RestController
@RequestMapping("/api/v1/race-control/events/{eventId}/day-progress")
@RaceControlStaff
public class DayProgressController {

    private final DayProgressService dayProgress;
    private final RaceControlService raceControlService;

    public DayProgressController(DayProgressService dayProgress, RaceControlService raceControlService) {
        this.dayProgress = dayProgress;
        this.raceControlService = raceControlService;
    }

    /** The current span, the spans around it and how far ahead of or behind the plan the day is. */
    @GetMapping
    public DayProgressDto get(@PathVariable long eventId) {
        return DayProgressDto.from(dayProgress.progress(eventId));
    }

    /**
     * Abandons the span's races that have not been called to the grid, so a part of the day can be cut short or
     * dropped. {@code POST /spans/{spanId}/skip}; RACE_DIRECTOR or ADMIN; 409 when nothing is left to skip. Answers
     * with the number abandoned. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/spans/{spanId}/skip")
    @DirectorOrAdmin
    public SkipSpanResponse skip(@PathVariable long eventId, @PathVariable long spanId) {
        return new SkipSpanResponse(raceControlService.skipSpan(CurrentOfficial.actor(), eventId, spanId));
    }
}
