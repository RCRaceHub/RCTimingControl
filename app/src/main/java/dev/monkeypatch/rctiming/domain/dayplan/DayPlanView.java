package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;

import java.util.List;
import java.util.Map;

/**
 * An event's stored plan with ids, the read form of {@link DayPlanSpec} (#870). {@code classFormats} is the format each
 * event class runs to now, by event class id: its snapshot with the override laid over it, and where a group still
 * holds rules of its own (saved before the planner edited class formats) those rules in place of that.
 */
public record DayPlanView(Long eventId, List<Day> days, Map<Long, RaceFormatConfig> classFormats) {

    /** A view with no class formats, for a plan read by code that does not need them. */
    public DayPlanView(Long eventId, List<Day> days) {
        this(eventId, days, Map.of());
    }

    public record Day(DayPlan plan, List<Span> spans) {}

    public record Span(DaySpan span, List<Group> groups) {}

    public record Group(DayClassGroup group, List<Long> eventClassIds) {}
}
