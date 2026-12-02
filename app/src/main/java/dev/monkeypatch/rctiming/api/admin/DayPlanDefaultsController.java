package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.DayPlanDefaultsDto;
import dev.monkeypatch.rctiming.security.AnyOfficial;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The day planner's starting numbers under {@code /api/v1/admin/day-plan-defaults}. Read only, any official; nothing
 * here depends on an event.
 */
@RestController
@RequestMapping("/api/v1/admin/day-plan-defaults")
@AnyOfficial
public class DayPlanDefaultsController {

    /** What a new span of each type starts with. {@code GET}; any official. */
    @GetMapping
    public DayPlanDefaultsDto defaults() {
        return DayPlanDefaultsDto.current();
    }
}
