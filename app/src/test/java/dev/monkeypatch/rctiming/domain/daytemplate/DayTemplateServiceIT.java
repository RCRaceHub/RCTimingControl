package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanSpec;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanView;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Saving a day plan as a template, starting another event's plan from it, and managing templates (#871). */
class DayTemplateServiceIT extends AbstractIntegrationTest {

    private static final TimedRaceConfig RULES = new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);
    private Actor ACTOR;

    @Autowired DayTemplateService service;
    @Autowired DayPlanService plans;
    @Autowired UserRepository userRepository;
    @Autowired EventRepository eventRepository;
    @Autowired RacingClassRepository racingClassRepository;
    @Autowired EventClassRepository eventClassRepository;

    @BeforeEach
    void anOfficial() {
        // The audit rows point at a real user
        User user = new User();
        user.setEmail("template-" + UUID.randomUUID() + "@test.com");
        user.setPasswordHash("x");
        user.setFirstName("Staff");
        user.setLastName("User");
        user.setRoles(Set.of(Role.ADMIN));
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        ACTOR = Actor.official(userRepository.save(user).getId());
    }

    @Test
    void aTemplateSavedFromOneEventStartsAnotherEventsPlanOnItsOwnClasses() {
        Long racingA = newRacingClass();
        Long racingB = newRacingClass();
        Long source = newEvent();
        Long sourceA = newEventClass(source, racingA);
        Long sourceB = newEventClass(source, racingB);
        plans.replace(source, new DayPlanSpec(List.of(new DayPlanSpec.Day("2026-11-29", 600, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, "Quali", 90, 120, false, false, false, List.of(
                        new DayPlanSpec.Group("Buggies", 3, true, List.of(sourceA), RULES),
                        new DayPlanSpec.Group("Others", 1, false, List.of(sourceB), RULES))),
                new DayPlanSpec.Span(SpanType.FINALS, null, 60, 120, true, true, false, List.of())
        )))));

        DayTemplate saved = service.saveFromEvent(ACTOR, source, "  Club day  ", "Two groups", false);

        assertThat(saved.getName()).isEqualTo("Club day");
        assertThat(saved.getBody().days().get(0).startMinute()).isEqualTo(600);
        assertThat(saved.getBody().days().get(0).spans().get(0).groups().get(0).racingClassIds()).containsExactly(racingA);

        Long target = newEvent();
        Long targetA = newEventClass(target, racingA);
        Long extra = newEventClass(target, newRacingClass());

        DayTemplateService.Applied applied = service.apply(ACTOR, target, saved.getId(), false);

        assertThat(applied.skippedClasses()).isEqualTo(1);
        DayPlanView.Span quali = applied.plan().days().get(0).spans().get(0);
        assertThat(quali.span().getName()).isEqualTo("Quali");
        assertThat(quali.span().isInterlaced()).isFalse();
        assertThat(quali.groups()).hasSize(2);
        assertThat(quali.groups().get(0).group().getRounds()).isEqualTo(3);
        assertThat(quali.groups().get(0).group().isMixClasses()).isTrue();
        assertThat(quali.groups().get(1).group().isMixClasses()).isFalse();
        assertThat(quali.groups().get(0).eventClassIds()).containsExactly(targetA);
        assertThat(quali.groups().get(1).eventClassIds()).isEmpty();
        assertThat(plans.problems(target)).anyMatch(p -> p.contains("not in a group"));
        assertThat(extra).isNotNull();
    }

    @Test
    void twoEventClassesOfOneRacingClassAreNotPutInTwoGroupsOfASpan() {
        Long racing = newRacingClass();
        Long source = newEvent();
        Long first = newEventClass(source, racing);
        Long second = newEventClass(source, racing);
        plans.replace(source, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of(
                        new DayPlanSpec.Group("A", 1, false, List.of(first), RULES),
                        new DayPlanSpec.Group("B", 1, false, List.of(second), RULES))))))));
        DayTemplate saved = service.saveFromEvent(ACTOR, source, "Twin " + UUID.randomUUID(), null, false);

        DayTemplateService.Applied applied = service.apply(ACTOR, source, saved.getId(), false);

        List<DayPlanView.Group> groups = applied.plan().days().get(0).spans().get(0).groups();
        assertThat(groups.get(0).eventClassIds()).containsExactlyInAnyOrder(first, second);
        assertThat(groups.get(1).eventClassIds()).isEmpty();
    }

    @Test
    void applyingKeepsThePlanDatesTheEventAlreadyHas() {
        Long event = newEvent();
        plans.replace(event, new DayPlanSpec(List.of(new DayPlanSpec.Day("2026-12-06", 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of()))))));
        DayTemplate saved = service.saveFromEvent(ACTOR, event, "Dated " + UUID.randomUUID(), null, false);

        DayTemplateService.Applied applied = service.apply(ACTOR, event, saved.getId(), false);

        assertThat(applied.plan().days().get(0).plan().getPlanDate()).isEqualTo("2026-12-06");
    }

    @Test
    void aClassAddedLaterJoinsTheGroupOfTheSameNameAndGroupedClassesStayPut() {
        Long racingA = newRacingClass();
        Long racingB = newRacingClass();
        Long racingC = newRacingClass();
        Long source = newEvent();
        Long sourceA = newEventClass(source, racingA);
        Long sourceB = newEventClass(source, racingB);
        Long sourceC = newEventClass(source, racingC);
        plans.replace(source, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 600, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, "Quali", 90, 120, false, false, false, List.of(
                        new DayPlanSpec.Group("Buggies", 3, false, List.of(sourceA, sourceC), RULES),
                        new DayPlanSpec.Group("Others", 1, false, List.of(sourceB), RULES))))))));
        DayTemplate template = service.saveFromEvent(ACTOR, source, "Late " + UUID.randomUUID(), null, false);

        // The target event starts with class A and B, then C is added the way an import adds it
        Long target = newEvent();
        Long targetA = newEventClass(target, racingA);
        Long targetB = newEventClass(target, racingB);
        service.apply(ACTOR, target, template.getId(), false);
        Long targetC = newEventClass(target, racingC);

        DayTemplateService.Placed placed = service.placeNewClasses(ACTOR, target, template.getId());

        assertThat(placed.placed()).isEqualTo(1);
        assertThat(placed.unplaced()).isZero();
        List<DayPlanView.Group> groups = plans.get(target).days().get(0).spans().get(0).groups();
        assertThat(groups.get(0).eventClassIds()).containsExactlyInAnyOrder(targetA, targetC);
        assertThat(groups.get(1).eventClassIds()).containsExactly(targetB);
        // Running it again changes nothing
        assertThat(service.placeNewClasses(ACTOR, target, template.getId()).placed()).isZero();
    }

    @Test
    void aClassTheTemplateDoesNotHoldIsLeftWithoutAGroup() {
        Long racingA = newRacingClass();
        Long source = newEvent();
        Long sourceA = newEventClass(source, racingA);
        plans.replace(source, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 600, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, "Quali", 90, 120, false, false, false, List.of(
                        new DayPlanSpec.Group("Buggies", 3, false, List.of(sourceA), RULES))))))));
        DayTemplate template = service.saveFromEvent(ACTOR, source, "Unknown " + UUID.randomUUID(), null, false);
        Long target = newEvent();
        newEventClass(target, racingA);
        service.apply(ACTOR, target, template.getId(), false);
        newEventClass(target, newRacingClass());

        DayTemplateService.Placed placed = service.placeNewClasses(ACTOR, target, template.getId());

        assertThat(placed.placed()).isZero();
        assertThat(placed.unplaced()).isEqualTo(1);
    }

    @Test
    void applyingOnlyIfEmptyIsRefusedForAnEventThatHasAPlan() {
        Long event = eventWithPlan();
        DayTemplate saved = service.saveFromEvent(ACTOR, event, "Guard " + UUID.randomUUID(), null, false);

        assertThatThrownBy(() -> service.apply(ACTOR, event, saved.getId(), true))
                .isInstanceOf(StateConflictException.class);
        assertThat(service.apply(ACTOR, newEvent(), saved.getId(), true).plan().days()).hasSize(1);
    }

    @Test
    void savingAnEventWithNoPlanIsRefused() {
        Long event = newEvent();

        assertThatThrownBy(() -> service.saveFromEvent(ACTOR, event, "Empty " + UUID.randomUUID(), null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNameIsUniqueIgnoringCaseAndMustNotBeBlank() {
        Long event = eventWithPlan();
        String name = "Name " + UUID.randomUUID();
        service.saveFromEvent(ACTOR, event, name, null, false);

        assertThatThrownBy(() -> service.saveFromEvent(ACTOR, event, name.toUpperCase(), null, false))
                .isInstanceOf(StateConflictException.class);
        assertThatThrownBy(() -> service.saveFromEvent(ACTOR, event, "   ", null, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void savingUnderAnExistingNameCanReplaceItKeepingItsId() {
        Long event = eventWithPlan();
        String name = "Same " + UUID.randomUUID();
        DayTemplate first = service.saveFromEvent(ACTOR, event, name, null, false);
        plans.replace(event, new DayPlanSpec(List.of(
                new DayPlanSpec.Day(null, 540, List.of()), new DayPlanSpec.Day(null, 540, List.of()))));

        DayTemplate again = service.saveFromEvent(ACTOR, event, name, null, true);

        assertThat(again.getId()).isEqualTo(first.getId());
        assertThat(service.findById(first.getId()).getBody().days()).hasSize(2);
    }

    @Test
    void aTemplateCanBeRenamedAndDeleted() {
        Long event = eventWithPlan();
        DayTemplate first = service.saveFromEvent(ACTOR, event, "First " + UUID.randomUUID(), null, false);
        DayTemplate second = service.saveFromEvent(ACTOR, event, "Second " + UUID.randomUUID(), null, false);

        assertThatThrownBy(() -> service.update(ACTOR, second.getId(), first.getName(), null))
                .isInstanceOf(StateConflictException.class);
        DayTemplate renamed = service.update(ACTOR, first.getId(), first.getName(), "Now described");
        assertThat(renamed.getDescription()).isEqualTo("Now described");

        service.delete(ACTOR, first.getId());

        assertThatThrownBy(() -> service.findById(first.getId())).isInstanceOf(EntityNotFoundException.class);
        assertThat(service.findAll()).extracting(DayTemplate::getId).contains(second.getId())
                .doesNotContain(first.getId());
    }

    private Long eventWithPlan() {
        Long event = newEvent();
        plans.replace(event, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of()))))));
        return event;
    }

    private Long newEvent() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Template " + UUID.randomUUID().toString().substring(0, 8));
        event.setEventDate(LocalDate.of(2026, 11, 29));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return eventRepository.save(event).getId();
    }

    private Long newRacingClass() {
        Instant now = Instant.now();
        RacingClass racingClass = new RacingClass();
        racingClass.setName("Class-" + UUID.randomUUID().toString().substring(0, 8));
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        return racingClassRepository.save(racingClass).getId();
    }

    private Long newEventClass(Long eventId, Long racingClassId) {
        EventClass eventClass = new EventClass();
        eventClass.setEventId(eventId);
        eventClass.setRacingClassId(racingClassId);
        eventClass.setConfigSnapshot(RULES);
        return eventClassRepository.save(eventClass).getId();
    }
}
