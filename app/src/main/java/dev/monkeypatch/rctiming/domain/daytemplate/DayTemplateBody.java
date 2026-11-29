package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.StartType;

import java.util.List;

/**
 * The plan a {@link DayTemplate} holds, stored as one JSON document (#871). It has the shape of an event's day plan
 * with two differences: no calendar date, because a template is not tied to a day, and classes are the club's racing
 * class ids, not an event's class ids, so the template fits any event that enters those classes.
 *
 * @param days the days in order; a template for a one-day meeting has one
 */
public record DayTemplateBody(List<Day> days) {

    /** A missing day list means no days. */
    public DayTemplateBody {
        days = days == null ? List.of() : days;
    }

    /** One day; {@code startMinute} is minutes after midnight. */
    public record Day(int startMinute, List<Span> spans) {
        /** A missing span list means no spans. */
        public Day {
            spans = spans == null ? List.of() : spans;
        }
    }

    /** One span, with the same fields as {@code DaySpan}. */
    public record Span(SpanType type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                       boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                       Boolean seedsQualifying, List<Group> groups, Boolean autoLength) {
        /**
         * A missing group list means no groups; a template saved before practice had its own length has none, and one
         * saved before timed practice seeds qualifying.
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

        /** A span with {@code seedsQualifying} defaulted to true. */
        public Span(SpanType type, String name, int windowMinutes, int gapSeconds, boolean interlaced,
                    boolean autoAdvance, boolean countEarlierDays, Integer heatMinutes, StartType startType,
                    List<Group> groups) {
            this(type, name, windowMinutes, gapSeconds, interlaced, autoAdvance, countEarlierDays, heatMinutes,
                    startType, true, groups, false);
        }
    }

    /**
     * One class group: its racing classes and the rules they run to (null for none yet). {@code mixClasses} is true
     * only where the official ticked "race together"; by default each class has its own heats and result.
     */
    public record Group(String name, int rounds, boolean mixClasses, List<Long> racingClassIds,
                        RaceFormatConfig rules) {
        /** A missing class list means no classes. */
        public Group {
            racingClassIds = racingClassIds == null ? List.of() : racingClassIds;
        }
    }
}
