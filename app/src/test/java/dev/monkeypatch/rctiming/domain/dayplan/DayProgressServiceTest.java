package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.club.ClubProfile;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery.SpanRaces;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DayProgressServiceTest {

    private static final long EVENT = 7;
    private static final TimedRaceConfig RULES = new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 0, 0);

    private final DayPlanService dayPlans = mock(DayPlanService.class);
    private final DayProgressQuery races = mock(DayProgressQuery.class);
    private final ClubProfileService club = mock(ClubProfileService.class);
    private final EventClassRepository eventClasses = mock(EventClassRepository.class);
    private final RaceFormatService raceFormats = mock(RaceFormatService.class);

    @BeforeEach
    void setUp() {
        ClubProfile profile = new ClubProfile();
        profile.setTimezone("UTC");
        when(club.getProfile()).thenReturn(Optional.of(profile));
        // 09:00 start: qualifying 10 heats of 5 minutes with no gap = 50 minutes, then lunch 30, then finals window 40
        DayPlan plan = new DayPlan();
        plan.setDayNumber(1);
        plan.setStartMinute(540);
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of(new DayPlanView.Day(plan, List.of(
                span(1, SpanType.QUALIFYING, "Qualifying", 50, true, true),
                span(2, SpanType.BREAK, "Lunch", 30, false, true),
                span(3, SpanType.FINALS, "Finals", 40, true, true))))));
    }

    private static DayPlanView.Span span(long id, SpanType type, String name, int window, boolean group, boolean advance) {
        DaySpan span = new DaySpan();
        span.setId(id);
        span.setSpanType(type);
        span.setName(name);
        span.setWindowMinutes(window);
        span.setGapSeconds(0);
        span.setAutoAdvance(advance);
        List<DayPlanView.Group> groups = List.of();
        if (group && type.holdsGroups()) {
            DayClassGroup g = new DayClassGroup();
            g.setName("All");
            g.setRules(RULES);
            groups = List.of(new DayPlanView.Group(g, List.of(1L)));
        }
        return new DayPlanView.Span(span, groups);
    }

    private DayProgressService serviceAt(int hour, int minute) {
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z").plusSeconds(hour * 3600L + minute * 60L),
                ZoneOffset.UTC);
        return new DayProgressService(dayPlans, races, club, eventClasses, raceFormats, clock);
    }

    @Test
    void reportsWhenTheFirstRaceStartedAgainstThePlannedStart() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 1, 0, 9, List.of())));
        when(races.firstStartBySpan(EVENT)).thenReturn(Map.of(1L, Instant.parse("2026-11-29T09:12:30Z")));

        var progress = serviceAt(9, 20).progress(EVENT);

        assertThat(progress.plannedStartMinute()).isEqualTo(9 * 60);
        assertThat(progress.actualStartMinute()).isEqualTo(9 * 60 + 12);
        assertThat(progress.startOffsetMinutes()).isEqualTo(12);
        assertThat(progress.basis()).isEqualTo("PLAN");
    }

    @Test
    void reportsAnEarlyStartAsNegative() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 1, 0, 9, List.of())));
        when(races.firstStartBySpan(EVENT)).thenReturn(Map.of(1L, Instant.parse("2026-11-29T08:55:00Z")));

        assertThat(serviceAt(9, 0).progress(EVENT).startOffsetMinutes()).isEqualTo(-5);
    }

    @Test
    void hasNoStartOffsetBeforeAnyRaceStarts() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 0, 0, 10, List.of())));

        var progress = serviceAt(8, 0).progress(EVENT);

        assertThat(progress.actualStartMinute()).isNull();
        assertThat(progress.startOffsetMinutes()).isNull();
        // Before the first race the estimate is the plan's end
        assertThat(progress.estimatedEndMinute()).isEqualTo(progress.plannedEndMinute());
    }

    @Test
    void movesTheEstimateFromNowWhenTodaysDayHasNotStartedAndIsAlreadyLate() {
        DayPlan plan = new DayPlan();
        plan.setDayNumber(1);
        plan.setStartMinute(540);
        plan.setPlanDate("2026-11-29");
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of(new DayPlanView.Day(plan, List.of(
                span(1, SpanType.QUALIFYING, "Qualifying", 50, true, true))))));
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 0, 0, 10, List.of())));

        var progress = serviceAt(9, 20).progress(EVENT);

        assertThat(progress.behindMinutes()).isEqualTo(20);
        assertThat(progress.estimatedEndMinute()).isEqualTo(progress.plannedEndMinute() + 20);
    }

    @Test
    void estimatesAnUnplannedEventFromTheRacesStillToRun() {
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of()));
        when(races.remainingRaces(EVENT)).thenReturn(List.of(
                new DayProgressQuery.RemainingRace(1L, "QUALIFIER"), new DayProgressQuery.RemainingRace(1L, "FINAL")));
        EventClass ec = new EventClass();
        ec.setId(1L);
        ec.setConfigSnapshot(RULES);
        when(eventClasses.findByEventId(EVENT)).thenReturn(List.of(ec));
        when(raceFormats.raceDurationMs(any(EventClass.class), any(RoundType.class))).thenReturn(5 * 60_000L);
        when(raceFormats.getEffectiveConfig(any())).thenReturn(RULES);

        var progress = serviceAt(10, 0).progress(EVENT);

        assertThat(progress.planned()).isFalse();
        assertThat(progress.basis()).isEqualTo("RUN_ORDER");
        // Two 5-minute races, each followed by the default 2-minute gap, from 10:00
        assertThat(progress.estimatedEndMinute()).isEqualTo(10 * 60 + 14);
    }

    @Test
    void answersNothingForAnEventWithNoPlan() {
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of()));

        assertThat(serviceAt(9, 0).progress(EVENT).planned()).isFalse();
        assertThat(serviceAt(9, 0).progress(EVENT).raceSpans()).isEmpty();
    }

    @Test
    void isNotBehindBeforeAnyRaceHasStarted() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 0, 0, 10, List.of(1L, 2L))));

        var progress = serviceAt(8, 0).progress(EVENT);

        assertThat(progress.started()).isFalse();
        assertThat(progress.behindMinutes()).isZero();
        assertThat(progress.spans().get(0).state()).isEqualTo(DayProgressService.SpanState.CURRENT);
    }

    @Test
    void isBehindWhenHalfTheSpanTookLongerThanPlanned() {
        // 5 of 10 heats done is due at 09:25, but it is 09:40
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 6, 5, 4, List.of())));

        var progress = serviceAt(9, 40).progress(EVENT);

        assertThat(progress.behindMinutes()).isEqualTo(15);
        // The plan ends at 09:00 + 50 + 30 + 40 = 11:00 (the finals have no heats yet, so their window counts)
        assertThat(progress.plannedEndMinute()).isEqualTo(11 * 60);
        assertThat(progress.estimatedEndMinute()).isEqualTo(11 * 60 + 15);
    }

    @Test
    void isAheadWhenTheDayRunsFast() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 6, 5, 4, List.of())));

        assertThat(serviceAt(9, 15).progress(EVENT).behindMinutes()).isEqualTo(-10);
    }

    @Test
    void marksFinishedSpansDoneAndLaterOnesLater() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 10, 10, 0, List.of()), 3L, new SpanRaces(3, 1, 0, 2, List.of())));

        var progress = serviceAt(10, 0).progress(EVENT);

        assertThat(progress.spans()).extracting(DayProgressService.SpanProgress::state).containsExactly(
                DayProgressService.SpanState.DONE, DayProgressService.SpanState.DONE,
                DayProgressService.SpanState.CURRENT);
    }

    @Test
    void isCompleteWhenEveryRaceHasFinished() {
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(10, 10, 10, 0, List.of()), 3L, new SpanRaces(3, 3, 3, 0, List.of())));

        assertThat(serviceAt(11, 0).progress(EVENT).complete()).isTrue();
    }

    @Test
    void listsTheRacesOfEverySpanOfEveryDayWithItsDayNumber() {
        DayPlan day1 = new DayPlan();
        day1.setDayNumber(1);
        day1.setStartMinute(540);
        DayPlan day2 = new DayPlan();
        day2.setDayNumber(2);
        day2.setStartMinute(540);
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of(
                new DayPlanView.Day(day1, List.of(span(1, SpanType.QUALIFYING, "Qualifying", 50, true, true))),
                new DayPlanView.Day(day2, List.of(span(2, SpanType.FINALS, "Finals", 40, true, true))))));
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(
                1L, new SpanRaces(2, 2, 2, 0, List.of(10L, 11L)), 2L, new SpanRaces(1, 0, 0, 1, List.of(12L))));

        var progress = serviceAt(10, 0).progress(EVENT);

        assertThat(progress.raceSpans())
                .extracting(DayProgressService.RaceSpan::name, DayProgressService.RaceSpan::dayNumber,
                        DayProgressService.RaceSpan::raceIds).containsExactly(
                tuple("Qualifying", 1, List.of(10L, 11L)),
                tuple("Finals", 2, List.of(12L)));
    }

    private void planWithFreePracticeFirst() {
        DayPlan plan = new DayPlan();
        plan.setDayNumber(1);
        plan.setStartMinute(540);
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of(new DayPlanView.Day(plan, List.of(
                span(1, SpanType.FREE_PRACTICE, "Free practice", 30, false, true),
                span(2, SpanType.QUALIFYING, "Qualifying", 50, true, true))))));
    }

    @Test
    void aFreePracticeSpanIsCurrentUntilItsSessionIsStopped() {
        planWithFreePracticeFirst();
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(2L, new SpanRaces(3, 0, 0, 3, List.of(7L))));

        var before = serviceAt(9, 0).progress(EVENT);
        assertThat(before.spans().get(0).state()).isEqualTo(DayProgressService.SpanState.CURRENT);
        assertThat(before.spans().get(0).practiceSessionId()).isNull();

        when(races.practiceBySpan(EVENT)).thenReturn(Map.of(1L, new DayProgressQuery.PracticeRun(40L, true, false)));
        var running = serviceAt(9, 10).progress(EVENT);
        assertThat(running.spans().get(0).state()).isEqualTo(DayProgressService.SpanState.CURRENT);
        assertThat(running.spans().get(0).practiceSessionId()).isEqualTo(40L);
        assertThat(running.spans().get(0).practiceRunning()).isTrue();

        when(races.practiceBySpan(EVENT)).thenReturn(Map.of(1L, new DayProgressQuery.PracticeRun(40L, false, true)));
        var after = serviceAt(9, 35).progress(EVENT);
        assertThat(after.spans().get(0).state()).isEqualTo(DayProgressService.SpanState.DONE);
        assertThat(after.spans().get(1).state()).isEqualTo(DayProgressService.SpanState.CURRENT);
    }

    @Test
    void aFreePracticeSpanIsLeftBehindOnceALaterSpanHasStarted() {
        planWithFreePracticeFirst();
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(2L, new SpanRaces(3, 1, 0, 2, List.of(7L))));

        assertThat(serviceAt(9, 40).progress(EVENT).spans().get(0).state())
                .isEqualTo(DayProgressService.SpanState.DONE);
    }

    @Test
    void aFreePracticeSpanIsNeverBehindAndKeepsTheDayOpen() {
        DayPlan plan = new DayPlan();
        plan.setDayNumber(1);
        plan.setStartMinute(540);
        when(dayPlans.get(EVENT)).thenReturn(new DayPlanView(EVENT, List.of(new DayPlanView.Day(plan, List.of(
                span(1, SpanType.QUALIFYING, "Qualifying", 50, true, true),
                span(2, SpanType.FREE_PRACTICE, "Free practice", 30, false, true))))));
        when(races.racesBySpan(EVENT)).thenReturn(Map.of(1L, new SpanRaces(3, 3, 3, 0, List.of(7L))));

        var progress = serviceAt(10, 15).progress(EVENT);

        assertThat(progress.spans().get(1).state()).isEqualTo(DayProgressService.SpanState.CURRENT);
        assertThat(progress.behindMinutes()).isZero();
        assertThat(progress.complete()).isFalse();
    }
}
