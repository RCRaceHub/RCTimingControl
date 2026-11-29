package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository.EventClassRef;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Stores and checks an event's day plan (#870). The plan is additive to the old per-class formats: nothing here
 * changes how a race runs yet, and the planner is reachable only while the experimental switch is on (#886).
 *
 * <p>Saving ({@link #replace}) refuses what could never be valid: a break holding groups, a class that is not in
 * the event, or in two groups of one span. Gaps that a half-built plan has, such as no qualifying span yet, are
 * not refused but reported by {@link #problems}, so the screen can save as the official goes and show what is
 * still missing. Writes run in the caller's write transaction.
 */
@Service
public class DayPlanService {

    private final DayPlanRepository plans;
    private final DaySpanRepository spans;
    private final DayClassGroupRepository groups;
    private final EventRepository events;
    private final EventClassRepository eventClasses;

    public DayPlanService(DayPlanRepository plans, DaySpanRepository spans, DayClassGroupRepository groups,
                          EventRepository events, EventClassRepository eventClasses) {
        this.plans = plans;
        this.spans = spans;
        this.groups = groups;
        this.events = events;
        this.eventClasses = eventClasses;
    }

    /**
     * The event's plan, with no days when none has been made.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such event
     */
    @Transactional(readOnly = true)
    public DayPlanView get(Long eventId) {
        events.requireExists(eventId);
        List<DayPlanView.Day> days = new ArrayList<>();
        for (DayPlan plan : plans.findByEventId(eventId)) {
            List<DayPlanView.Span> spanViews = new ArrayList<>();
            for (DaySpan span : spans.findByDayPlanId(plan.getId())) {
                List<DayPlanView.Group> groupViews = new ArrayList<>();
                for (DayClassGroup group : groups.findBySpanId(span.getId())) {
                    groupViews.add(new DayPlanView.Group(group, groups.findClassIds(group.getId())));
                }
                spanViews.add(new DayPlanView.Span(span, groupViews));
            }
            days.add(new DayPlanView.Day(plan, spanViews));
        }
        return new DayPlanView(eventId, days);
    }

    /**
     * Replaces the event's whole plan with {@code spec}: the old days, spans and groups are deleted and the new ones
     * written, in one transaction, so a refused plan leaves the old one in place.
     *
     * @throws IllegalArgumentException (HTTP 400) when the spec breaks a rule listed on the class
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such event
     */
    @Transactional
    public DayPlanView replace(Long eventId, DayPlanSpec spec) {
        events.requireExists(eventId);
        Set<Long> eventClassIds = new HashSet<>();
        for (EventClassRef ref : eventClasses.findRefsByEventId(eventId)) {
            eventClassIds.add(ref.id());
        }
        validate(spec, eventClassIds);

        for (DayPlan old : plans.findByEventId(eventId)) {
            plans.deleteById(old.getId());
        }
        int dayNumber = 1;
        for (DayPlanSpec.Day day : spec.days()) {
            DayPlan plan = new DayPlan();
            plan.setEventId(eventId);
            plan.setDayNumber(dayNumber++);
            plan.setPlanDate(day.planDate());
            plan.setStartMinute(day.startMinute());
            plans.save(plan);
            int spanPosition = 0;
            for (DayPlanSpec.Span s : day.spans()) {
                DaySpan span = new DaySpan();
                span.setDayPlanId(plan.getId());
                span.setPosition(spanPosition++);
                span.setSpanType(s.type());
                span.setName(s.name());
                span.setWindowMinutes(s.windowMinutes());
                span.setGapSeconds(s.gapSeconds());
                span.setInterlaced(s.interlaced());
                span.setAutoAdvance(s.autoAdvance());
                span.setCountEarlierDays(s.countEarlierDays());
                spans.save(span);
                int groupPosition = 0;
                for (DayPlanSpec.Group g : s.groups()) {
                    DayClassGroup group = new DayClassGroup();
                    group.setSpanId(span.getId());
                    group.setPosition(groupPosition++);
                    group.setName(g.name());
                    group.setRules(g.rules());
                    groups.save(group);
                    groups.replaceClasses(group.getId(), span.getId(), g.eventClassIds());
                }
            }
        }
        return get(eventId);
    }

    /**
     * What is still missing from the plan before heats can be made from it, in words for the planner's checks line:
     * no qualifying or finals span, or an entered class that a qualifying or finals span leaves out of every group.
     * Empty when the plan is complete.
     */
    @Transactional(readOnly = true)
    public List<String> problems(Long eventId) {
        DayPlanView view = get(eventId);
        List<String> problems = new ArrayList<>();
        boolean hasQualifying = false;
        boolean hasFinals = false;
        Set<Long> entered = new HashSet<>();
        eventClasses.findRefsByEventId(eventId).forEach(ref -> entered.add(ref.id()));
        for (DayPlanView.Day day : view.days()) {
            for (DayPlanView.Span span : day.spans()) {
                SpanType type = span.span().getSpanType();
                if (type != SpanType.QUALIFYING && type != SpanType.FINALS) {
                    continue;
                }
                hasQualifying |= type == SpanType.QUALIFYING;
                hasFinals |= type == SpanType.FINALS;
                Set<Long> grouped = new HashSet<>();
                span.groups().forEach(g -> grouped.addAll(g.eventClassIds()));
                int missing = (int) entered.stream().filter(id -> !grouped.contains(id)).count();
                if (missing > 0) {
                    problems.add(missing + (missing == 1 ? " class is" : " classes are") + " not in a group in day "
                            + day.plan().getDayNumber() + " " + type.name().toLowerCase());
                }
            }
        }
        if (!hasQualifying) {
            problems.add("The plan has no qualifying span");
        }
        if (!hasFinals) {
            problems.add("The plan has no finals span");
        }
        return problems;
    }

    private static void validate(DayPlanSpec spec, Set<Long> eventClassIds) {
        if (spec == null || spec.days() == null) {
            throw new IllegalArgumentException("A day plan needs its days");
        }
        for (DayPlanSpec.Day day : spec.days()) {
            if (day.startMinute() < 0 || day.startMinute() > 1439) {
                throw new IllegalArgumentException("A day must start between 00:00 and 23:59");
            }
            for (DayPlanSpec.Span span : day.spans()) {
                if (span.type() == null) {
                    throw new IllegalArgumentException("A span needs a type");
                }
                if (span.windowMinutes() < 0 || span.gapSeconds() < 0) {
                    throw new IllegalArgumentException("A span's length and gap cannot be negative");
                }
                if (!span.type().holdsGroups() && !span.groups().isEmpty()) {
                    throw new IllegalArgumentException("A break cannot hold class groups");
                }
                Set<Long> seen = new HashSet<>();
                for (DayPlanSpec.Group group : span.groups()) {
                    if (group.name() == null || group.name().isBlank()) {
                        throw new IllegalArgumentException("A class group needs a name");
                    }
                    for (Long eventClassId : group.eventClassIds()) {
                        if (!eventClassIds.contains(eventClassId)) {
                            throw new IllegalArgumentException(
                                    "Class " + eventClassId + " is not entered in this event");
                        }
                        if (!seen.add(eventClassId)) {
                            throw new IllegalArgumentException("Class " + eventClassId
                                    + " is in more than one group of the " + span.type().name().toLowerCase()
                                    + " span");
                        }
                    }
                }
            }
        }
    }
}
