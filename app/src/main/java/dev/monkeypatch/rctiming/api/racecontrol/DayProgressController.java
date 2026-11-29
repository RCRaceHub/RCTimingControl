package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.DayProgressDto;
import dev.monkeypatch.rctiming.domain.dayplan.DayProgressService;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    public DayProgressController(DayProgressService dayProgress) {
        this.dayProgress = dayProgress;
    }

    /** The current span, the spans around it and how far ahead of or behind the plan the day is. */
    @GetMapping
    public DayProgressDto get(@PathVariable long eventId) {
        return DayProgressDto.from(dayProgress.progress(eventId));
    }
}
