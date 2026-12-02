package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.dayplan.DayPlanDefaults;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;

import java.util.List;

/**
 * The response of {@code GET /api/v1/admin/day-plan-defaults}: what a new span starts with.
 *
 * @param gapSeconds the pause between races a new span starts with, in seconds
 * @param spans      the target window, in minutes, of a new span of each type
 */
public record DayPlanDefaultsDto(int gapSeconds, List<SpanDto> spans) {

    /** A span type and the window a new span of it starts with, in minutes. */
    public record SpanDto(SpanType type, int windowMinutes) {
    }


    /** The planner's current defaults. */
    public static DayPlanDefaultsDto current() {
        return new DayPlanDefaultsDto(DayPlanDefaults.GAP_SECONDS,
                DayPlanDefaults.spans().stream().map(d -> new SpanDto(d.type(), d.windowMinutes())).toList());
    }
}
