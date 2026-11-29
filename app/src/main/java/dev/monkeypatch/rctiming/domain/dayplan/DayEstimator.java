package dev.monkeypatch.rctiming.domain.dayplan;

import java.util.ArrayList;
import java.util.List;

/**
 * Works out when each span of a day starts and ends, and when the day finishes (#880). Pure: it reads only its
 * arguments, so the planner screen, the generate review and race control's day progress all call it the same way and
 * a test needs no Spring or database.
 *
 * <p>A span has a target {@code windowMinutes}. When it holds class groups its contents (every heat's length plus
 * the gap after each heat but the last) stretch or shrink the span, so the span lasts as long as its contents and
 * every later span shifts. A span with no groups, such as a break or free practice, lasts exactly its window.
 * Whether heats alternate between groups or run group by group does not change the total, so it is not an input.
 * All times are minutes after midnight; a span that runs past midnight is not handled, the planner warns before then.
 */
public final class DayEstimator {

    private DayEstimator() {
    }

    /**
     * One class group's workload in a span: {@code heats} heats of {@code heatMinutes} each (rounds times the heats
     * the drivers need in one round).
     */
    public record GroupLoad(int heats, int heatMinutes) {}

    /** A span as the estimator sees it. */
    public record SpanInput(SpanType type, int windowMinutes, int gapSeconds, List<GroupLoad> groups) {}

    /**
     * How a span's contents compare with its window.
     */
    public enum Fit { EXACT, STRETCHED, SHRUNK }

    /**
     * One span's estimate. {@code windowEnd} is where the target window would have ended from the span's start;
     * {@code end} is where the span really ends. {@code spareMinutes} is the window less the contents (negative when
     * stretched), zero when the span has no contents to measure.
     */
    public record SpanEstimate(int start, int windowEnd, int end, int contentsMinutes, int spareMinutes, Fit fit) {}

    /** The whole day: one estimate per input span, in order, and the minute the day ends. */
    public record DayEstimate(List<SpanEstimate> spans, int endMinute) {}

    /** Estimates a day that starts at {@code startMinute}. */
    public static DayEstimate estimate(int startMinute, List<SpanInput> spans) {
        List<SpanEstimate> out = new ArrayList<>();
        int cursor = startMinute;
        for (SpanInput span : spans) {
            int heats = span.groups().stream().mapToInt(GroupLoad::heats).sum();
            int contents = 0;
            for (GroupLoad group : span.groups()) {
                contents += group.heats() * group.heatMinutes();
            }
            if (heats > 1) {
                contents += (int) Math.ceil((heats - 1) * span.gapSeconds() / 60.0);
            }
            boolean measured = contents > 0;
            int length = measured ? contents : span.windowMinutes();
            Fit fit = !measured || contents == span.windowMinutes() ? Fit.EXACT
                    : contents > span.windowMinutes() ? Fit.STRETCHED : Fit.SHRUNK;
            int spare = measured ? span.windowMinutes() - contents : 0;
            out.add(new SpanEstimate(cursor, cursor + span.windowMinutes(), cursor + length, contents, spare, fit));
            cursor += length;
        }
        return new DayEstimate(List.copyOf(out), cursor);
    }
}
