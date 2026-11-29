package dev.monkeypatch.rctiming.domain.dayplan;

import java.util.List;

/** An event's stored plan with ids, the read form of {@link DayPlanSpec} (#870). */
public record DayPlanView(Long eventId, List<Day> days) {

    public record Day(DayPlan plan, List<Span> spans) {}

    public record Span(DaySpan span, List<Group> groups) {}

    public record Group(DayClassGroup group, List<Long> eventClassIds) {}
}
