package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.domain.dayplan.DayProgressService.DayProgress;
import dev.monkeypatch.rctiming.domain.dayplan.DayProgressService.RaceSpan;
import dev.monkeypatch.rctiming.domain.dayplan.DayProgressService.SpanProgress;

import java.util.List;

/**
 * Where the day is against its plan, for race control's day progress banner (#882). Times are minutes after
 * midnight in the club's time zone; {@code behindMinutes} is negative when the day is ahead of the plan.
 *
 * @param raceSpans every span of every day with its races, in plan order
 * @param planned whether the event has a day plan; false means no plan banner
 * @param plannedStartMinute when the plan starts the day, null without a plan
 * @param actualStartMinute when the first race actually started, null before it does
 * @param startOffsetMinutes minutes after the planned start the first race started, negative when early (#1031)
 * @param estimateBasis {@code PLAN}, {@code RUN_ORDER} (no plan: from the races still to run) or {@code NONE}; with
 *                      {@code NONE} there is no estimated finish to show
 */
public record DayProgressDto(boolean planned, boolean started, boolean complete, int dayNumber, int behindMinutes,
                             int plannedEndMinute, int estimatedEndMinute, List<Span> spans,
                             List<RaceSpanDto> raceSpans, Integer plannedStartMinute, Integer actualStartMinute,
                             Integer startOffsetMinutes, String estimateBasis) {

    /** A span of any day with its races, for grouping the run order and marking where a day ends. */
    public record RaceSpanDto(long id, String name, int dayNumber, List<Long> raceIds) {
        static RaceSpanDto from(RaceSpan s) {
            return new RaceSpanDto(s.spanId(), s.name(), s.dayNumber(), s.raceIds());
        }
    }

    /** One span of the day: its planned times, its races so far and where it stands (DONE, CURRENT or LATER). */
    public record Span(long id, String name, String type, int plannedStart, int plannedEnd, int racesTotal,
                       int racesFinished, int racesPending, List<Long> raceIds, boolean autoAdvance,
                       String state, Long practiceSessionId, boolean practiceRunning) {
        static Span from(SpanProgress s) {
            return new Span(s.spanId(), s.name(), s.type().name(), s.plannedStart(), s.plannedEnd(), s.racesTotal(),
                    s.racesFinished(), s.racesPending(), s.raceIds(), s.autoAdvance(), s.state().name(),
                    s.practiceSessionId(), s.practiceRunning());
        }
    }

    public static DayProgressDto from(DayProgress p) {
        return new DayProgressDto(p.planned(), p.started(), p.complete(), p.dayNumber(), p.behindMinutes(),
                p.plannedEndMinute(), p.estimatedEndMinute(), p.spans().stream().map(Span::from).toList(),
                p.raceSpans().stream().map(RaceSpanDto::from).toList(), p.plannedStartMinute(),
                p.actualStartMinute(), p.startOffsetMinutes(), p.basis());
    }
}
