package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.dayplan.DaySpan;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

/**
 * Decides whether auto run carries straight on from one span of the day plan into the next or waits for the race
 * director (#881). A span's {@code autoAdvance} switch says what happens when its last heat has finished: on means
 * the next span's heats follow after the usual gap, off means auto run holds until the director confirms, which is
 * when seeded finals or line-ups get checked.
 *
 * <p>Only active while the experimental day planner switch is on; with it off every method answers as if there
 * were no plan, so auto run behaves exactly as before. Called from {@link AutoRunService} on the scheduler thread
 * and on request threads; each call is a couple of single-row reads.
 */
@Service
public class SpanHandover {

    private final DaySpanRepository spans;
    private final ExperimentalSettingsService experimental;

    public SpanHandover(DaySpanRepository spans, ExperimentalSettingsService experimental) {
        this.spans = spans;
        this.experimental = experimental;
    }

    /** What auto run waits on: the span that is about to start. */
    public record Hold(String nextSpanName) {}

    /**
     * Whether the run holds between two spans.
     *
     * @param finishedSpanId the span of the race that just finished, or null for a race made without a plan
     * @param nextSpanId     the span of the next race, or null for a race made without a plan
     * @return the hold to apply, or empty when the spans are the same, either is unknown, the span that ended
     *         carries on by itself, or the day planner switch is off
     */
    public Optional<Hold> holdBetween(Long finishedSpanId, Long nextSpanId) {
        if (finishedSpanId == null || nextSpanId == null || finishedSpanId.equals(nextSpanId)
                || !experimental.get().dayPlanner()) {
            return Optional.empty();
        }
        Optional<DaySpan> finished = spans.findById(finishedSpanId);
        Optional<DaySpan> next = spans.findById(nextSpanId);
        if (finished.isEmpty() || next.isEmpty() || finished.get().isAutoAdvance()) {
            return Optional.empty();
        }
        return Optional.of(new Hold(nameOf(next.get())));
    }

    /**
     * Whether the next race belongs to a day plan span, in which case the span's own switch replaces the event's
     * older "hold before the finals" setting.
     */
    public boolean planDriven(Long nextSpanId) {
        return nextSpanId != null && experimental.get().dayPlanner();
    }

    /** The span's name, or its type in words when the planner left it unnamed. */
    public static String nameOf(DaySpan span) {
        String name = span.getName();
        return name == null || name.isBlank()
                ? span.getSpanType().name().toLowerCase(Locale.ROOT).replace('_', ' ') : name;
    }
}
