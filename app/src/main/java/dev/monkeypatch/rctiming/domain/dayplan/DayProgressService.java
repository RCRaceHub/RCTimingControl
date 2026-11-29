package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.club.ClubProfile;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.ShikabaneConfig;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery.PracticeRun;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery.SpanRaces;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the day is against its plan (#882): the span being run, the next one, how far ahead of or behind the plan
 * the day is, and when it now looks like finishing. Called by race control's day progress banner on request threads;
 * reads only, on the read pool.
 *
 * <p>The plan's own times come from {@link DayEstimator} (a span lasts as long as its heats, or its window when it
 * has none to measure). The actual day is compared with them at one point: the first race that has not finished.
 * That race is due at its span's planned start plus the share of the span already finished, and the gap between that
 * and the club's clock now is how far behind (positive) or ahead (negative) the day is. The estimated end of day is
 * the planned end moved by the same gap. It is an estimate: it assumes the rest of the day keeps to its plan, and it
 * reads 0 until the first race of the day has started. All times are minutes after midnight in the club's time zone.
 * Only answers while the experimental day planner switch is on.
 */
@Service
public class DayProgressService {

    private final DayPlanService dayPlans;
    private final DayProgressQuery races;
    private final ExperimentalSettingsService experimental;
    private final ClubProfileService clubProfileService;
    private final Clock clock;

    @Autowired
    public DayProgressService(DayPlanService dayPlans, DayProgressQuery races, ExperimentalSettingsService experimental,
                              ClubProfileService clubProfileService) {
        this(dayPlans, races, experimental, clubProfileService, Clock.systemUTC());
    }

    DayProgressService(DayPlanService dayPlans, DayProgressQuery races, ExperimentalSettingsService experimental,
                       ClubProfileService clubProfileService, Clock clock) {
        this.dayPlans = dayPlans;
        this.races = races;
        this.experimental = experimental;
        this.clubProfileService = clubProfileService;
        this.clock = clock;
    }

    /** Where a span stands. */
    public enum SpanState { DONE, CURRENT, LATER }

    /**
     * One span of the day for the banner.
     *
     * @param racesPending  races not yet on the grid, which a skip would abandon
     * @param raceIds       the span's races, so race control can group its run order
     * @param autoAdvance whether auto run carries on into the next span by itself or waits for the director
     * @param practiceSessionId the open practice session started from a free practice span (idle, running or
     *                          stopped), or null for none
     * @param practiceRunning   whether that session is running now
     */
    public record SpanProgress(long spanId, String name, SpanType type, int plannedStart, int plannedEnd,
                               int racesTotal, int racesFinished, int racesPending, List<Long> raceIds,
                               boolean autoAdvance, SpanState state, Long practiceSessionId,
                               boolean practiceRunning) {}

    /**
     * The races of one span of any day of the plan, so race control can group its whole run order by span and mark
     * where one day ends and the next begins.
     *
     * @param dayNumber the plan day the span belongs to, from 1
     */
    public record RaceSpan(long spanId, String name, int dayNumber, List<Long> raceIds) {}

    /**
     * The day's progress; {@code planned} is false when the switch is off or the event has no plan, and then the
     * other fields are empty.
     *
     * @param behindMinutes     minutes behind the plan, negative when ahead
     * @param plannedEndMinute  when the plan ends the day
     * @param estimatedEndMinute when the day now looks like ending
     * @param started           whether any race has started, since before that the plan cannot be behind
     * @param dayNumber         which day of the plan the figures are for
     * @param raceSpans         the races of every span of every day, in plan order, for the run order's headings
     */
    public record DayProgress(boolean planned, boolean started, int dayNumber, int behindMinutes,
                              int plannedEndMinute, int estimatedEndMinute, boolean complete,
                              List<SpanProgress> spans, List<RaceSpan> raceSpans) {
        static DayProgress none() {
            return new DayProgress(false, false, 0, 0, 0, 0, false, List.of(), List.of());
        }
    }

    /**
     * The progress of the event's plan.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such event
     */
    @ReadTransaction
    public DayProgress progress(long eventId) {
        DayPlanView view = dayPlans.get(eventId);
        if (!experimental.get().dayPlanner() || view.days().isEmpty()) {
            return DayProgress.none();
        }
        Map<Long, SpanRaces> counts = races.racesBySpan(eventId);
        Map<Long, PracticeRun> practice = races.practiceBySpan(eventId);
        DayPlanView.Day day = currentDay(view, counts, practice);
        List<DayEstimator.SpanInput> inputs = new ArrayList<>();
        for (DayPlanView.Span span : day.spans()) {
            inputs.add(input(span, counts.get(span.span().getId())));
        }
        DayEstimator.DayEstimate estimate = DayEstimator.estimate(day.plan().getStartMinute(), inputs);

        int current = -1;
        boolean started = false;
        for (int i = 0; i < day.spans().size(); i++) {
            SpanRaces raced = counts.get(day.spans().get(i).span().getId());
            started |= raced != null && raced.started() > 0;
            if (current < 0 && (raced == null || raced.finished() < raced.total())
                    && (holdsRaces(day.spans().get(i), raced) || freePracticeToRun(day, i, counts, practice))) {
                current = i;
            }
        }
        int behind = 0;
        // A free practice has no races to be behind on: its time is the track being open
        boolean freeIsCurrent = current >= 0 && day.spans().get(current).span().getSpanType() == SpanType.FREE_PRACTICE;
        if (started && current >= 0 && !freeIsCurrent) {
            DayEstimator.SpanEstimate at = estimate.spans().get(current);
            SpanRaces raced = counts.get(day.spans().get(current).span().getId());
            double share = raced == null || raced.total() == 0 ? 0 : (double) raced.finished() / raced.total();
            int due = at.start() + (int) Math.round(share * (at.end() - at.start()));
            behind = nowMinute() - due;
        }
        List<SpanProgress> out = new ArrayList<>();
        for (int i = 0; i < day.spans().size(); i++) {
            DaySpan span = day.spans().get(i).span();
            SpanRaces raced = counts.get(span.getId());
            DayEstimator.SpanEstimate at = estimate.spans().get(i);
            SpanState state = current < 0 || i < current ? SpanState.DONE : i == current ? SpanState.CURRENT : SpanState.LATER;
            PracticeRun run = practice.get(span.getId());
            out.add(new SpanProgress(span.getId(), spanName(span), span.getSpanType(), at.start(), at.end(),
                    raced == null ? 0 : raced.total(), raced == null ? 0 : raced.finished(),
                    raced == null ? 0 : raced.pending(), raced == null ? List.of() : raced.raceIds(),
                    span.isAutoAdvance(), state, run == null ? null : run.sessionId(),
                    run != null && run.running()));
        }
        return new DayProgress(true, started, day.plan().getDayNumber(), behind, estimate.endMinute(),
                estimate.endMinute() + behind, current < 0 && started, List.copyOf(out), raceSpans(view, counts));
    }

    /** Every span of every day that has races, in plan order. */
    private static List<RaceSpan> raceSpans(DayPlanView view, Map<Long, SpanRaces> counts) {
        List<RaceSpan> out = new ArrayList<>();
        for (DayPlanView.Day day : view.days()) {
            for (DayPlanView.Span span : day.spans()) {
                SpanRaces raced = counts.get(span.span().getId());
                if (raced != null && !raced.raceIds().isEmpty()) {
                    out.add(new RaceSpan(span.span().getId(), spanName(span.span()), day.plan().getDayNumber(),
                            raced.raceIds()));
                }
            }
        }
        return List.copyOf(out);
    }

    /** The first day with a race still to run, else the last day. */
    private static DayPlanView.Day currentDay(DayPlanView view, Map<Long, SpanRaces> counts,
                                              Map<Long, PracticeRun> practice) {
        for (DayPlanView.Day day : view.days()) {
            for (int i = 0; i < day.spans().size(); i++) {
                DayPlanView.Span span = day.spans().get(i);
                SpanRaces raced = counts.get(span.span().getId());
                if (raced == null ? span.span().getSpanType().holdsGroups() && !span.groups().isEmpty()
                        || freePracticeToRun(day, i, counts, practice)
                        : raced.finished() < raced.total()) {
                    return day;
                }
            }
        }
        return view.days().get(view.days().size() - 1);
    }

    /**
     * Whether the span at {@code index} is a free practice that is still to be run: no session started from it has
     * been stopped, and no later span of the day has started a race (a day that has moved on leaves it behind).
     */
    private static boolean freePracticeToRun(DayPlanView.Day day, int index, Map<Long, SpanRaces> counts,
                                             Map<Long, PracticeRun> practice) {
        DaySpan span = day.spans().get(index).span();
        if (span.getSpanType() != SpanType.FREE_PRACTICE) {
            return false;
        }
        PracticeRun run = practice.get(span.getId());
        if (run != null && run.stopped()) {
            return false;
        }
        for (int j = index + 1; j < day.spans().size(); j++) {
            SpanRaces later = counts.get(day.spans().get(j).span().getId());
            if (later != null && later.started() > 0) {
                return false;
            }
        }
        return true;
    }

    /** A span counts as one with races to run when it has races made, or groups that will get races. */
    private static boolean holdsRaces(DayPlanView.Span span, SpanRaces raced) {
        return raced != null || (span.span().getSpanType() != SpanType.FREE_PRACTICE
                && span.span().getSpanType().holdsGroups() && !span.groups().isEmpty());
    }

    private DayEstimator.SpanInput input(DayPlanView.Span span, SpanRaces raced) {
        DaySpan s = span.span();
        List<DayEstimator.GroupLoad> loads = new ArrayList<>();
        int minutes = s.getSpanType().isPractice() && s.getHeatMinutes() != null ? s.getHeatMinutes()
                : span.groups().stream().map(g -> heatMinutes(g.group().getRules(), s.getSpanType()))
                .filter(m -> m > 0).findFirst().orElse(0);
        if (raced != null && raced.total() > 0 && minutes > 0) {
            loads.add(new DayEstimator.GroupLoad(raced.total(), minutes));
        }
        return new DayEstimator.SpanInput(s.getSpanType(), s.getWindowMinutes(), s.getGapSeconds(), loads);
    }

    /** A heat's length in minutes from a group's rules; 0 when the rules set none (lap-count heats, no rules). */
    static int heatMinutes(RaceFormatConfig rules, SpanType type) {
        return switch (rules) {
            case null -> 0;
            case TimedRaceConfig timed -> timed.durationMinutes();
            case BumpUpConfig bumpUp -> bumpUp.heatDurationMinutes();
            case PointsFinalsConfig points -> type == SpanType.FINALS
                    ? points.finalDurationMinutes() : points.heatDurationMinutes();
            case ShikabaneConfig shikabane -> shikabane.heatLaps() > 0 ? 0 : shikabane.heatDurationMinutes();
        };
    }

    /**
     * The span's name, or its kind in words when the planner left it unnamed: a practice span says whether it is free,
     * timed or seeded.
     */
    public static String spanName(DaySpan span) {
        String name = span.getName();
        if (name != null && !name.isBlank()) {
            return name;
        }
        if (span.getSpanType() == SpanType.SEEDED_PRACTICE && !span.isSeedsQualifying()) {
            return "timed practice";
        }
        return span.getSpanType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    private int nowMinute() {
        ZoneId zone = clubProfileService.getProfile().map(ClubProfile::getTimezone).map(ZoneId::of)
                .orElse(ZoneId.systemDefault());
        LocalTime now = clock.instant().atZone(zone).toLocalTime();
        return now.getHour() * 60 + now.getMinute();
    }
}
