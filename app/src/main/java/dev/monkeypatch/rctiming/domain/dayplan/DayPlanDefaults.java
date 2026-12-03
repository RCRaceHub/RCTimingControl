package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;

import java.util.List;

/**
 * What a new span of each type starts with in the day planner, so a client built only on the API starts from the same
 * numbers as the admin screen. Served by {@code GET /api/v1/admin/day-plan-defaults}. Pure and stateless; runs on any
 * thread and in no transaction. Windows are minutes; the gap is seconds.
 */
public final class DayPlanDefaults {

    /** A span type with the target window a new span of it starts with. */
    public record SpanDefault(SpanType type, int windowMinutes) {
    }

    /** The pause between races a new span starts with, in seconds; the span's own box can change it. */
    public static final int GAP_SECONDS = RaceFormatConfig.DEFAULT_GAP_SECONDS;

    private DayPlanDefaults() {
    }

    /** The starting window of every span type, in the order the planner offers them. */
    public static List<SpanDefault> spans() {
        return List.of(
                new SpanDefault(SpanType.FREE_PRACTICE, 30),
                new SpanDefault(SpanType.SEEDED_PRACTICE, 60),
                new SpanDefault(SpanType.QUALIFYING, 120),
                new SpanDefault(SpanType.FINALS, 150),
                new SpanDefault(SpanType.ONE_OFF, 30),
                new SpanDefault(SpanType.BREAK, 30));
    }
}
