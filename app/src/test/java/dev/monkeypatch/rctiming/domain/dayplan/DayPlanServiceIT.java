package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.RaceFormatTemplate;
import dev.monkeypatch.rctiming.domain.format.RaceFormatTemplateRepository;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Storing, reading back and checking an event's day plan (#870). */
class DayPlanServiceIT extends AbstractIntegrationTest {

    private static final TimedRaceConfig RULES = new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);

    @Autowired DayPlanService service;
    @Autowired EventRepository eventRepository;
    @Autowired RacingClassRepository racingClassRepository;
    @Autowired EventClassRepository eventClassRepository;
    @Autowired RaceFormatTemplateRepository templateRepository;

    @Test
    void aSavedPlanReadsBackWithItsSpansGroupsAndClasses() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        Long b = newEventClass(eventId);

        DayPlanView view = service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                span(SpanType.QUALIFYING, 120, List.of(new DayPlanSpec.Group("Group 1", 1, false, List.of(a, b), RULES))),
                span(SpanType.BREAK, 35, List.of()),
                span(SpanType.FINALS, 150, List.of(new DayPlanSpec.Group("Group 1", 1, false, List.of(a, b), null))))))));

        assertThat(view.days()).hasSize(1);
        DayPlanView.Day day = view.days().get(0);
        assertThat(day.plan().getDayNumber()).isEqualTo(1);
        assertThat(day.plan().getStartMinute()).isEqualTo(540);
        assertThat(day.spans()).extracting(s -> s.span().getSpanType())
                .containsExactly(SpanType.QUALIFYING, SpanType.BREAK, SpanType.FINALS);
        DayPlanView.Group group = day.spans().get(0).groups().get(0);
        assertThat(group.eventClassIds()).containsExactlyInAnyOrder(a, b);
        // The rules a group was saved with move onto its classes, and the group keeps none
        assertThat(group.group().getRules()).isNull();
        assertThat(view.classFormats()).containsEntry(a, RULES).containsEntry(b, RULES);
        assertThat(day.spans().get(0).span().isInterlaced()).isTrue();
        assertThat(group.group().isMixClasses()).isFalse();
        assertThat(group.group().getRounds()).isEqualTo(1);
        assertThat(service.problems(eventId)).isEmpty();
    }

    @Test
    void savingAgainReplacesThePreviousPlan() {
        Long eventId = newEvent();
        service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.QUALIFYING, 60, List.of()))))));

        DayPlanView view = service.replace(eventId, new DayPlanSpec(List.of(
                new DayPlanSpec.Day("2026-11-29", 600, List.of(span(SpanType.FINALS, 90, List.of()))),
                new DayPlanSpec.Day("2026-11-30", 540, List.of(span(SpanType.FINALS, 60, List.of()))))));

        assertThat(view.days()).extracting(d -> d.plan().getDayNumber()).containsExactly(1, 2);
        assertThat(view.days().get(0).spans()).hasSize(1);
        assertThat(view.days().get(0).spans().get(0).span().getSpanType()).isEqualTo(SpanType.FINALS);
    }

    @Test
    void aClassInTwoGroupsOfOneSpanIsRefusedAndTheOldPlanStays() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.QUALIFYING, 60, List.of()))))));

        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.QUALIFYING, 60, List.of(
                        new DayPlanSpec.Group("G1", 1, false, List.of(a), null),
                        new DayPlanSpec.Group("G2", 1, false, List.of(a), null))))))))
        ).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("one group per span");

        assertThat(service.get(eventId).days().get(0).spans().get(0).groups()).isEmpty();
    }

    @Test
    void aClassFromAnotherEventAndAGroupInABreakAreRefused() {
        Long eventId = newEvent();
        Long foreign = newEventClass(newEvent());

        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.QUALIFYING, 60,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(foreign), null))))))))
        ).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not entered");
        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.BREAK, 30, List.of(new DayPlanSpec.Group("G1", 1, false, List.of(), null)))))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("break");
    }

    @Test
    void problemsListsMissingSpansAndUngroupedClasses() {
        Long eventId = newEvent();
        newEventClass(eventId);
        service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.QUALIFYING, 60, List.of()))))));

        assertThat(service.problems(eventId)).containsExactly(
                "1 class is not in a group in any qualifying span", "The plan has no finals span");
    }

    @Test
    void rulesTheFormatsPageWouldRefuseAreRefusedAndAClassWithTwoDifferentRulesIsRefused() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        BumpUpConfig tooManyRounds = new BumpUpConfig(3, 5, 2, 10, 3, StartType.GRID, StartType.GRID,
                QualifyingType.FASTEST_LAP, 1, 0, 50, 0);
        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(span(SpanType.QUALIFYING, 60,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(a), tooManyRounds)))))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Rounds of finals");

        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                span(SpanType.QUALIFYING, 60, List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), RULES))),
                span(SpanType.FINALS, 60, List.of(new DayPlanSpec.Group("F", 1, false, List.of(a),
                        new TimedRaceConfig(9, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0))))))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("two groups with different rules");
    }

    @Test
    void aClassFormatSavedWithThePlanReplacesTheSnapshotAndOverrideButKeepsTheTemplate() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        TimedRaceConfig edited = new TimedRaceConfig(8, StartType.ROLLING, QualifyingType.FASTEST_LAP, 1, 0);

        RaceFormatTemplate template = new RaceFormatTemplate();
        template.setName("T-" + UUID.randomUUID());
        template.setConfig(new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0));
        template.setCreatedAt(Instant.now());
        template.setUpdatedAt(Instant.now());
        Long templateId = templateRepository.save(template).getId();
        EventClass ec = eventClassRepository.findById(a).orElseThrow();
        ec.setTemplateId(templateId);
        eventClassRepository.save(ec);

        DayPlanView view = service.replace(eventId, new DayPlanSpec(
                List.of(new DayPlanSpec.Day(null, 540, List.of(span(SpanType.QUALIFYING, 60,
                        List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), null)))))),
                java.util.Map.of(a, edited)));

        assertThat(view.classFormats()).containsEntry(a, edited);
        EventClass saved = eventClassRepository.findById(a).orElseThrow();
        assertThat(saved.getConfigSnapshot()).isEqualTo(edited);
        assertThat(saved.getConfigOverride()).isNull();
        assertThat(saved.getTemplateId()).isEqualTo(templateId);
    }

    @Test
    void aFormatThatIsTheClassesCurrentOneLeavesItsOverrideAndTemplateAlone() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        EventClass ec = eventClassRepository.findById(a).orElseThrow();
        ec.setConfigOverride(java.util.Map.of("durationMinutes", 9));
        eventClassRepository.save(ec);
        DayPlanView before = service.replace(eventId, new DayPlanSpec(List.of()));
        RaceFormatConfig current = before.classFormats().get(a);

        service.replace(eventId, new DayPlanSpec(List.of(), java.util.Map.of(a, current)));

        assertThat(eventClassRepository.findById(a).orElseThrow().getConfigOverride()).containsEntry("durationMinutes", 9);
    }

    @Test
    void aFormatForAClassOfAnotherEventIsRefused() {
        Long eventId = newEvent();
        Long other = newEventClass(newEvent());

        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(
                List.of(new DayPlanSpec.Day(null, 540, List.of())), java.util.Map.of(other, RULES))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not in this event");
    }

    @Test
    void aTimedPracticeSpanIsSavedAsNotSeedingQualifyingAndOthersDefaultToSeeding() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        DayPlanSpec.Group group = new DayPlanSpec.Group("G", 1, false, List.of(a), null);

        DayPlanView view = service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, true, true, false, null, null, false,
                        List.of(group)),
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, true, true, false, List.of(group)))))));

        assertThat(view.days().get(0).spans()).extracting(s -> s.span().isSeedsQualifying())
                .containsExactly(false, true);
    }

    @Test
    void aPracticeSpanKeepsItsOwnHeatLengthAndStartAndOtherSpansRefuseThem() {
        Long eventId = newEvent();
        Long a = newEventClass(eventId);
        DayPlanSpec.Group group = new DayPlanSpec.Group("G", 1, false, List.of(a), null);

        DayPlanView view = service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, true, true, false, 4, StartType.STAGGER,
                        List.of(group)))))));

        DaySpan span = view.days().get(0).spans().get(0).span();
        assertThat(span.getHeatMinutes()).isEqualTo(4);
        assertThat(span.getStartType()).isEqualTo(StartType.STAGGER);
        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, true, true, false, 4, null,
                        List.of(group))))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("practice");
        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540,
                List.of(new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, true, true, false, 0, null,
                        List.of(group))))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("minutes");
    }

    @Test
    void anEmptyPlanClearsTheDaysAndAMissingGroupListIsAccepted() {
        Long eventId = newEvent();
        service.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, null))))));
        assertThat(service.get(eventId).days().get(0).spans().get(0).groups()).isEmpty();

        assertThat(service.replace(eventId, new DayPlanSpec(List.of())).days()).isEmpty();
    }

    @Test
    void aBadDateAndAnOutOfRangeStartAreRefused() {
        Long eventId = newEvent();
        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(
                new DayPlanSpec.Day("not a date", 540, List.of())))))
                .isInstanceOf(java.time.format.DateTimeParseException.class);
        assertThatThrownBy(() -> service.replace(eventId, new DayPlanSpec(List.of(
                new DayPlanSpec.Day(null, 1440, List.of())))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static DayPlanSpec.Span span(SpanType type, int minutes, List<DayPlanSpec.Group> groups) {
        return new DayPlanSpec.Span(type, null, minutes, 120, true, true, false, groups);
    }

    private Long newEvent() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Day plan " + UUID.randomUUID().toString().substring(0, 8));
        event.setEventDate(LocalDate.of(2026, 11, 29));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return eventRepository.save(event).getId();
    }

    private Long newEventClass(Long eventId) {
        Instant now = Instant.now();
        RacingClass racingClass = new RacingClass();
        racingClass.setName("Class-" + UUID.randomUUID().toString().substring(0, 8));
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        racingClass = racingClassRepository.save(racingClass);
        EventClass eventClass = new EventClass();
        eventClass.setEventId(eventId);
        eventClass.setRacingClassId(racingClass.getId());
        eventClass.setConfigSnapshot(RULES);
        return eventClassRepository.save(eventClass).getId();
    }
}
