package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.dayplan.DayPlanSpec;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.StartType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/**
 * The whole day plan as the planner screen saves it (#873). The plan is replaced in one go, so the screen sends every
 * day, span and group each time; ids are not sent because the plan is rewritten.
 */
public record SaveDayPlanRequest(@NotNull @Valid List<@NotNull @Valid Day> days, Map<Long, RaceFormatConfig> classFormats) {

    public record Day(String planDate, int startMinute, @NotNull @Valid List<@NotNull @Valid Span> spans) {}

    public record Span(@NotNull String type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                       boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                       Boolean seedsQualifying, List<@NotNull @Valid Group> groups, Boolean autoLength) {}

    public record Group(@NotNull String name, Integer rounds, boolean mixClasses, List<Long> eventClassIds,
                        RaceFormatConfig rules) {}

    /**
     * The domain form of the request.
     *
     * @throws IllegalArgumentException (HTTP 400) when a span type is not one of the known types
     */
    public DayPlanSpec toSpec() {
        return new DayPlanSpec(days.stream().map(d -> new DayPlanSpec.Day(d.planDate(), d.startMinute(),
                d.spans().stream().map(s -> new DayPlanSpec.Span(spanType(s.type()), s.name(),
                        s.windowMinutes(), s.gapSeconds(), s.interlaced(), s.autoAdvance(), s.countEarlierDays(),
                        s.heatMinutes(), s.startType(), s.seedsQualifying(),
                        s.groups() == null ? List.of() : s.groups().stream().map(g -> new DayPlanSpec.Group(
                                g.name(), g.rounds(), g.mixClasses(), g.eventClassIds(), g.rules())).toList(),
                        s.autoLength())).toList())).toList(), classFormats);
    }

    private static SpanType spanType(String name) {
        try {
            return SpanType.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown span type: " + name);
        }
    }
}
