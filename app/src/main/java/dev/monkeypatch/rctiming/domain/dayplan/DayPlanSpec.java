package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.StartType;

import java.util.List;
import java.util.Map;

/**
 * An event's whole plan as the planner screen edits it: the days, each with its spans, each with its class groups
 * (#870). {@link DayPlanService#replace} stores it in one go, so a screen can save the plan as it stands.
 * Positions are taken from list order and ids are left to the database.
 *
 * @param days the days in order; day numbers are 1, 2, 3 and so on
 * @param classFormats the race format each event class should run to, by event class id; a class not listed keeps
 *                     its format. The planner edits a class's format here, a span showing the slice that applies to it
 */
public record DayPlanSpec(List<Day> days, Map<Long, RaceFormatConfig> classFormats) {

    /** A missing map means no format changes. */
    public DayPlanSpec {
        classFormats = classFormats == null ? Map.of() : classFormats;
    }

    /** A plan that leaves every class's format as it is. */
    public DayPlanSpec(List<Day> days) {
        this(days, Map.of());
    }

    /** One day: {@code startMinute} is minutes after midnight, {@code planDate} an ISO date or null. */
    public record Day(String planDate, int startMinute, List<Span> spans) {}

    /**
     * One span; see {@link DaySpan} for what the switches mean. {@code heatMinutes} and {@code startType} are only for
     * practice spans: the heats' length and start in place of the class's format, or null to keep the class's.
     * {@code seedsQualifying} is false for a timed practice, whose results do not seed qualifying.
     */
    public record Span(SpanType type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                       boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                       Boolean seedsQualifying, List<Group> groups, Boolean autoLength) {
        /**
         * A missing group list means no groups, a missing {@code seedsQualifying} means true and a missing
         * {@code autoLength} means false: the span's length is its window, set by hand.
         */
        public Span {
            groups = groups == null ? List.of() : groups;
            seedsQualifying = seedsQualifying == null || seedsQualifying;
            autoLength = autoLength != null && autoLength;
        }

        /** A span whose length is set by hand. */
        public Span(SpanType type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                    boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                    Boolean seedsQualifying, List<Group> groups) {
            this(type, name, windowMinutes, gapSeconds, interlaced, autoAdvance, countEarlierDays, heatMinutes,
                    startType, seedsQualifying, groups, false);
        }

        /** A span with {@code seedsQualifying} defaulted to true, as every span was before timed practice. */
        public Span(SpanType type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                    boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                    List<Group> groups) {
            this(type, name, windowMinutes, gapSeconds, interlaced, autoAdvance, countEarlierDays, heatMinutes,
                    startType, true, groups, false);
        }

        /** A span that keeps its classes' format, as every span did before practice could set its own. */
        public Span(SpanType type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                    boolean autoAdvance, boolean countEarlierDays, List<Group> groups) {
            this(type, name, windowMinutes, gapSeconds, interlaced, autoAdvance, countEarlierDays, null, null, true, groups, false);
        }
    }

    /** One class group: the event classes it holds and the rules they run to (null for none yet). */
    public record Group(String name, Integer rounds, boolean mixClasses, List<Long> eventClassIds,
                        RaceFormatConfig rules) {
        /** A missing class list means no classes and a missing rounds count means one round. */
        public Group {
            rounds = rounds == null ? 1 : rounds;
            eventClassIds = eventClassIds == null ? List.of() : eventClassIds;
        }
    }
}
