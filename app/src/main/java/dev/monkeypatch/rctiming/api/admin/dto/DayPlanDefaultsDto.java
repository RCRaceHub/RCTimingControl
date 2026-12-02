package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.dayplan.DayPlanDefaults;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanDefaults.SpanDefault;

import java.util.List;

/**
 * The response of {@code GET /api/v1/admin/day-plan-defaults}: what a new span starts with.
 *
 * @param gapSeconds the pause between races a new span starts with, in seconds
 * @param spans      the target window, in minutes, of a new span of each type
 */
public record DayPlanDefaultsDto(int gapSeconds, List<SpanDefault> spans) {

    /** The planner's current defaults. */
    public static DayPlanDefaultsDto current() {
        return new DayPlanDefaultsDto(DayPlanDefaults.GAP_SECONDS, DayPlanDefaults.spans());
    }
}
