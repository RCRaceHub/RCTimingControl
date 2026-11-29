package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.dayplan.DayPlanEstimateService;
import dev.monkeypatch.rctiming.domain.dayplan.SpanLengthEstimator;

import java.util.List;

/**
 * The body of the planner's estimate answer (#869): one entry per span of the plan it was sent, in plan order across
 * the days. A span that is not measured (free practice, a break) or has nothing to measure has no {@code minutes}.
 * Each line says what a class (or a mixed group) adds, with its working in words.
 */
public record DayPlanEstimateResponse(List<SpanEstimateDto> spans) {

    /** One span: the suggested length with its gaps, the gap part of it, and the lines it came from. */
    public record SpanEstimateDto(Integer minutes, int gapMinutes, List<LineDto> lines) {}

    /** One line of the working; times are minutes. */
    public record LineDto(List<Long> eventClassIds, int entries, int races, int raceMinutes, int minutes,
                          String working) {}

    /** The response for the service's suggestions, one span each, in the same order. */
    public static DayPlanEstimateResponse from(List<DayPlanEstimateService.SpanSuggestion> suggestions) {
        return new DayPlanEstimateResponse(suggestions.stream().map(s -> {
            SpanLengthEstimator.Estimate e = s.estimate();
            if (e == null) {
                return new SpanEstimateDto(null, 0, List.of());
            }
            return new SpanEstimateDto(e.minutes(), e.gapMinutes(), e.lines().stream().map(l -> new LineDto(
                    l.eventClassIds(), l.entries(), l.races(), l.raceMinutes(), l.minutes(), l.working())).toList());
        }).toList());
    }
}
