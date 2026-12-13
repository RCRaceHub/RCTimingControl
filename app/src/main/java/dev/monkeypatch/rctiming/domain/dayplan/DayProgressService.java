package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.club.ClubProfile;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.Pacing;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.ShikabaneConfig;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery.PracticeRun;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery.SpanRaces;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Where the day is against its plan (#882): the span being run, the next one, how far ahead of or behind the plan
 * the day is, when the first race actually started against the plan, and when it now looks like finishing. Called by race control's day progress banner on request threads;
 * reads only, on the read pool.
 *
 * <p>The plan's own times come from {@link DayEstimator} (a span lasts as long as its heats, or its window when it
 * has none to measure). The actual day is compared with them at one point: the first race that has not finished.
 * That race is due at its span's planned start plus the share of the span already finished, and the gap between that
 * and the club's clock now is how far behind (positive) or ahead (negative) the day is. The estimated end of day is
 * the planned end moved by the same gap. It is an estimate: it assumes the rest of the day keeps to its plan, and it
 * reads 0 until the first race of the day has started. All times are minutes after midnight in the club's time zone.
 * Answers {@link DayProgress#none()} for an event with no plan.
 */
@Service
public class DayProgressService {

    private final DayPlanService dayPlans;
    private final DayProgressQuery races;
    private final ClubProfileService clubProfileService;
    private final EventClassRepository eventClasses;
    private final RaceFormatService raceFormats;
    private final Clock clock;

    @Autowired
    public DayProgressService(DayPlanService dayPlans, DayProgressQuery races,
                              ClubProfileService clubProfileService, EventClassRepository eventClasses,
                              RaceFormatService raceFormats) {
        this(dayPlans, races, clubProfileService, eventClasses, raceFormats, Clock.systemUTC());
    }

    DayProgressService(DayPlanService dayPlans, DayProgressQuery races, ClubProfileService clubProfileService,
                       EventClassRepository eventClasses, RaceFormatService raceFormats, Clock clock) {
        this.dayPlans = dayPlans;
        this.races = races;
        this.clubProfileService = clubProfileService;
        this.eventClasses = eventClasses;
        this.raceFormats = raceFormats;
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
     * The day's progress; {@code planned} is false when the event has no plan, and then the
     * other fields are empty.
     *
     * @param behindMinutes     minutes behind the plan, negative when ahead
     * @param plannedEndMinute  when the plan ends the day
     * @param estimatedEndMinute when the day now looks like ending
     * @param started           whether any race has started, since before that the plan cannot be behind
     * @param dayNumber         which day of the plan the figures are for
     * @param raceSpans         the races of every span of every day, in plan order, for the run order's headings
     * @param plannedStartMinute when the plan starts the day, null without a plan
     * @param actualStartMinute  when the day's first race actually started, null before it does
     * @param startOffsetMinutes minutes the first race started after the planned start (negative when early), null
     *                           until a race has started or without a plan
     * @param basis             how {@code estimatedEndMinute} was worked out: {@code PLAN}, {@code RUN_ORDER} (no
     *                          plan, from the races still to run) or {@code NONE} when it cannot be
     */
    public record DayProgress(boolean planned, boolean started, int dayNumber, int behindMinutes,
                              int plannedEndMinute, int estimatedEndMinute, boolean complete,
                              List<SpanProgress> spans, List<RaceSpan> raceSpans, Integer plannedStartMinute,
                              Integer actualStartMinute, Integer startOffsetMinutes, String basis) {
        static DayProgress none() {
            return new DayProgress(false, false, 0, 0, 0, 0, false, List.of(), List.of(), null, null, null, "NONE");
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
        if (view.days().isEmpty()) {
            return runOrderProgress(eventId);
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
        Map<Long, Instant> firstStarts = races.firstStartBySpan(eventId);
        Integer actualStart = day.spans().stream()
                .map(sp -> firstStarts.get(sp.span().getId())).filter(Objects::nonNull).min(Instant::compareTo)
                .map(this::minuteOf).orElse(null);
        Integer plannedStart = day.plan().getStartMinute();
        // A free practice has no races to be behind on: its time is the track being open
        boolean freeIsCurrent = current >= 0 && day.spans().get(current).span().getSpanType() == SpanType.FREE_PRACTICE;
        if (started && current >= 0 && !freeIsCurrent) {
            DayEstimator.SpanEstimate at = estimate.spans().get(current);
            SpanRaces raced = counts.get(day.spans().get(current).span().getId());
            double share = raced == null || raced.total() == 0 ? 0 : (double) raced.finished() / raced.total();
            int due = at.start() + (int) Math.round(share * (at.end() - at.start()));
            behind = nowMinute() - due;
        } else if (!started && isToday(day.plan().getPlanDate())) {
            // Nothing has started and the day's start has passed, so the day is running late already
            // Held at 0 once the planned end has passed, so a plan left over from earlier today does not grow without bound
            int late = nowMinute() - day.plan().getStartMinute();
            behind = nowMinute() > estimate.endMinute() ? 0 : Math.max(0, late);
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
                estimate.endMinute() + behind, current < 0 && started, List.copyOf(out), raceSpans(view, counts),
                plannedStart, actualStart, actualStart == null ? null : actualStart - plannedStart, "PLAN");
    }

    /**
     * An event with no day plan (#1031): when it looks like finishing from the races still to run (deliberately
     * pessimistic: a race running now counts at its full length), each as long as
     * its class's format says plus the format's gap, counted from the club's clock now. Answers
     * {@link DayProgress#none()} when no race is left or none of them has a length (lap-count heats). Without a plan
     * there is no planned start or end, so only the estimate and the actual start are given.
     */
    private DayProgress runOrderProgress(long eventId) {
        List<DayProgressQuery.RemainingRace> remaining = races.remainingRaces(eventId);
        if (remaining.isEmpty()) {
            return DayProgress.none();
        }
        Map<Long, EventClass> classes = new HashMap<>();
        eventClasses.findByEventId(eventId).forEach(c -> classes.put(c.getId(), c));
        long seconds = 0;
        for (DayProgressQuery.RemainingRace race : remaining) {
            EventClass ec = classes.get(race.eventClassId());
            RoundType type = RoundType.valueOf(race.roundType());
            Long ms = raceFormats.raceDurationMs(ec, type);
            if (ms == null) {
                continue;
            }
            seconds += ms / 1000 + gapSeconds(ec, type);
        }
        if (seconds == 0) {
            return DayProgress.none();
        }
        Instant first = races.firstStartBySpan(eventId).values().stream().min(Instant::compareTo).orElse(null);
        return new DayProgress(false, first != null, 0, 0, 0, nowMinute() + (int) Math.ceil(seconds / 60.0), false,
                List.of(), List.of(), null, first == null ? null : minuteOf(first), null, "RUN_ORDER");
    }

    /** The pause the class's format leaves after a race of this type, in seconds; the default when it has none. */
    private int gapSeconds(EventClass ec, RoundType type) {
        try {
            Pacing pacing = raceFormats.getEffectiveConfig(ec).pacing();
            return type == RoundType.FINAL ? pacing.finalsGapSeconds() : pacing.qualifyingGapSeconds();
        } catch (RuntimeException e) {
            return RaceFormatConfig.DEFAULT_GAP_SECONDS;
        }
    }

    /** Whether the plan day's date is today in the club's time zone; false when the day has no date. */
    private boolean isToday(String planDate) {
        if (planDate == null || planDate.isBlank()) {
            return false;
        }
        try {
            return LocalDate.parse(planDate).equals(clock.instant().atZone(zone()).toLocalDate());
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private int minuteOf(Instant instant) {
        LocalTime t = instant.atZone(zone()).toLocalTime();
        return t.getHour() * 60 + t.getMinute();
    }

    private ZoneId zone() {
        return clubProfileService.getProfile().map(ClubProfile::getTimezone).map(ZoneId::of)
                .orElse(ZoneId.systemDefault());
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
        return minuteOf(clock.instant());
    }
}
