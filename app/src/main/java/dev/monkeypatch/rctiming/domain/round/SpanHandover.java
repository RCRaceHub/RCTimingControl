package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.dayplan.DayProgressService;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpan;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Decides whether auto run carries straight on from one span of the day plan into the next or waits for the race
 * director (#881). A span's {@code autoAdvance} switch says what happens when its last heat has finished: on means
 * the next span's heats follow after the usual gap, off means auto run holds until the director confirms, which is
 * when seeded finals or line-ups get checked.
 *
 * <p>At a span boundary it also calculates the finals ({@link #seedFinals}).
 *
 * <p>Only active while the experimental day planner switch is on; with it off every method answers as if there
 * were no plan, so auto run behaves exactly as before. Called from {@link AutoRunService} on the scheduler thread
 * and on request threads; each call is a couple of single-row reads.
 */
@Service
public class SpanHandover {

    private static final Logger log = LoggerFactory.getLogger(SpanHandover.class);

    private final DaySpanRepository spans;
    private final ExperimentalSettingsService experimental;
    private final AutoFinalsSeedingService finalsSeeding;
    private final FinalsLineupService finalsLineup;

    public SpanHandover(DaySpanRepository spans, ExperimentalSettingsService experimental,
                        AutoFinalsSeedingService finalsSeeding, FinalsLineupService finalsLineup) {
        this.spans = spans;
        this.experimental = experimental;
        this.finalsSeeding = finalsSeeding;
        this.finalsLineup = finalsLineup;
    }

    /**
     * Seeds the event's finals from qualifying as a span ends, so the next span's heats have drivers (#881). When the
     * span carries straight on, the line-ups are confirmed too, so race control is not held on the line-up review
     * screen and the finals run after the usual gap. When the span waits, they are left unconfirmed: the director
     * reviews and edits them on the line-up screen, then confirms the hand-over. A class that cannot be calculated yet
     * is left for the director (it is named in the log), and a failure never stops auto run: the empty final then holds
     * it as before. Runs on the scheduler thread, each step in its own transaction.
     *
     * @param eventId       the event whose finals to calculate
     * @param confirmLineups true to confirm the line-ups after calculating, for a span that carries on by itself
     */
    public void seedFinals(long eventId, boolean confirmLineups) {
        Actor actor = Actor.system("auto-run");
        try {
            AutoFinalsSeedingService.CalculateAllResult result = finalsSeeding.reseedAll(actor, eventId, null);
            if (!result.skipped().isEmpty()) {
                log.info("Finals of event {} not calculated at the span hand-over: {}", eventId, result.skipped());
            }
            if (confirmLineups && !result.calculated().isEmpty()) {
                finalsLineup.confirm(actor, eventId);
            }
        } catch (RuntimeException e) {
            log.warn("Could not calculate the finals of event {} at the span hand-over: {}", eventId, e.getMessage());
        }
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
        return Optional.of(new Hold(DayProgressService.spanName(next.get())));
    }

    /**
     * Whether the day plan decides the hand-over between the two spans, in which case the span's own switch replaces
     * the event's older "hold before the finals" setting. False when either race has no span, so a race made without
     * the plan keeps the old behaviour.
     */
    public boolean planDriven(Long finishedSpanId, Long nextSpanId) {
        return finishedSpanId != null && nextSpanId != null && experimental.get().dayPlanner();
    }
}
