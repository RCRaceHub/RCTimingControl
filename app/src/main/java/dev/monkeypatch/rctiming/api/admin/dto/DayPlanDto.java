package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.dayplan.DayPlanView;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.StartType;

import java.util.List;
import java.util.Map;

/**
 * An event's day plan as the planner screen reads it (#873): the days, spans and class groups with their ids, and
 * {@code problems}, what is still missing before heats can be made, in words, and {@code classFormats}, the race
 * format each event class runs to by event class id (the planner shows each span's slice of it and saves edits to it).
 */
public record DayPlanDto(Long eventId, List<DayDto> days, List<String> problems,
                         Map<Long, RaceFormatConfig> classFormats) {

    /** One day; {@code startMinute} is minutes after midnight. */
    public record DayDto(int dayNumber, String planDate, int startMinute, List<SpanDto> spans) {}

    /** One span; {@code type} is the {@code SpanType} name. */
    public record SpanDto(Long id, String type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                          boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                          boolean seedsQualifying, List<GroupDto> groups, boolean autoLength) {}

    /** One class group: its rounds, whether its classes mix in shared heats, member event classes and rules. */
    public record GroupDto(Long id, String name, int rounds, boolean mixClasses, List<Long> eventClassIds,
                           RaceFormatConfig rules) {}

    public static DayPlanDto from(DayPlanView view, List<String> problems) {
        List<DayDto> days = view.days().stream().map(day -> new DayDto(
                day.plan().getDayNumber(), day.plan().getPlanDate(), day.plan().getStartMinute(),
                day.spans().stream().map(span -> new SpanDto(
                        span.span().getId(), span.span().getSpanType().name(), span.span().getName(),
                        span.span().getWindowMinutes(), span.span().getGapSeconds(), span.span().isInterlaced(),
                        span.span().isAutoAdvance(), span.span().isCountEarlierDays(),
                        span.span().getHeatMinutes(), span.span().getStartType(), span.span().isSeedsQualifying(),
                        span.groups().stream().map(g -> new GroupDto(g.group().getId(), g.group().getName(),
                                g.group().getRounds(), g.group().isMixClasses(), g.eventClassIds(), g.group().getRules())).toList(),
                        span.span().isAutoLength())).toList()))
                .toList();
        return new DayPlanDto(view.eventId(), days, problems, view.classFormats());
    }
}
