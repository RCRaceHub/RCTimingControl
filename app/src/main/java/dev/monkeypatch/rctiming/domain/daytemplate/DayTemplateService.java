package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanSpec;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanView;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository.EventClassRef;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The club's day templates (#871): save an event's day plan as a template, start another event's plan from one, and
 * rename or delete them. A template holds its classes as racing classes, so saving turns an event's class ids into
 * racing class ids and applying turns them back into the target event's class ids; a template class the event does not
 * enter is left out and counted. Applying replaces the event's whole plan through {@link DayPlanService#replace}, so it
 * keeps that service's checks. Each method that writes is one write transaction with its audit row; nothing here needs
 * RaceHub, and the planner it feeds is reachable only while the experimental switch is on (#886).
 */
@Service
public class DayTemplateService {

    private static final int MAX_NAME = 150;
    private static final int MAX_DESCRIPTION = 1000;

    private final DayTemplateRepository templates;
    private final DayPlanService plans;
    private final EventClassRepository eventClasses;
    private final AuditService audit;

    public DayTemplateService(DayTemplateRepository templates, DayPlanService plans,
                              EventClassRepository eventClasses, AuditService audit) {
        this.templates = templates;
        this.plans = plans;
        this.eventClasses = eventClasses;
        this.audit = audit;
    }

    /** The result of {@link #apply}: the event's new plan and how many racing classes of the template the event does not enter. */
    public record Applied(DayPlanView plan, int skippedClasses) {}

    /** The result of {@link #placeNewClasses}: classes put into a group, and classes still without one. */
    public record Placed(int placed, int unplaced) {}

    /** Every template, by name. */
    @ReadTransaction
    public List<DayTemplate> findAll() {
        return templates.findAllOrderByName();
    }

    /**
     * One template.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is none
     */
    @ReadTransaction
    public DayTemplate findById(Long id) {
        return templates.getOrThrow(id);
    }

    /**
     * Saves the event's current plan as a new template and records {@code DAY_TEMPLATE_SAVED}. When a template of that
     * name exists and {@code replaceExisting} is set, that template's plan is overwritten instead (it keeps its id, so
     * links to it stay), so a club does not pile up near-duplicates; plans already made from it are copies and do not
     * change. Without {@code replaceExisting} an existing name is refused.
     *
     * @throws IllegalArgumentException (HTTP 400) for a blank or over-long name, or an event with no plan to save
     * @throws StateConflictException (HTTP 409) when a template already has that name and {@code replaceExisting} is off
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such event
     */
    @Transactional
    public DayTemplate saveFromEvent(Actor actor, Long eventId, String name, String description,
                                     boolean replaceExisting) {
        String cleanName = cleanName(name);
        String cleanDescription = cleanDescription(description);
        DayTemplate existing = templates.findByNameIgnoreCase(cleanName).orElse(null);
        if (existing != null && !replaceExisting) {
            throw new StateConflictException("A day template called " + existing.getName() + " already exists");
        }
        DayPlanView plan = plans.get(eventId);
        if (plan.days().isEmpty()) {
            throw new IllegalArgumentException("This event has no day plan to save as a template");
        }
        Map<Long, Long> racingClassByEventClass = new HashMap<>();
        for (EventClassRef ref : eventClasses.findRefsByEventId(eventId)) {
            racingClassByEventClass.put(ref.id(), ref.racingClassId());
        }
        List<DayTemplateBody.Day> days = new ArrayList<>();
        for (DayPlanView.Day day : plan.days()) {
            List<DayTemplateBody.Span> spans = new ArrayList<>();
            for (DayPlanView.Span span : day.spans()) {
                List<DayTemplateBody.Group> groups = new ArrayList<>();
                for (DayPlanView.Group g : span.groups()) {
                    Set<Long> racingClasses = new LinkedHashSet<>();
                    for (Long eventClassId : g.eventClassIds()) {
                        Long racingClassId = racingClassByEventClass.get(eventClassId);
                        if (racingClassId != null) {
                            racingClasses.add(racingClassId);
                        }
                    }
                    groups.add(new DayTemplateBody.Group(g.group().getName(), g.group().getRounds(),
                            g.group().isMixClasses(), List.copyOf(racingClasses), g.group().getRules()));
                }
                var s = span.span();
                spans.add(new DayTemplateBody.Span(s.getSpanType(), s.getName(), s.getWindowMinutes(),
                        s.getGapSeconds(), s.isInterlaced(), s.isAutoAdvance(), s.isCountEarlierDays(),
                        s.getHeatMinutes(), s.getStartType(), s.isSeedsQualifying(), groups, s.isAutoLength()));
            }
            days.add(new DayTemplateBody.Day(day.plan().getStartMinute(), spans));
        }
        DayTemplate template = existing != null ? existing : new DayTemplate();
        template.setName(cleanName);
        template.setDescription(cleanDescription);
        template.setBody(new DayTemplateBody(days));
        templates.save(template);
        audit.entry(actor, existing != null ? "DAY_TEMPLATE_REPLACED" : "DAY_TEMPLATE_SAVED").entity("day_template", template.getId()).event(eventId)
                .summary("Saved the day plan of an event as the day template " + cleanName).record();
        return template;
    }

    /**
     * Renames a template and changes its description, and records {@code DAY_TEMPLATE_UPDATED}.
     *
     * @throws IllegalArgumentException (HTTP 400) for a blank or over-long name
     * @throws StateConflictException (HTTP 409) when another template has that name
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such template
     */
    @Transactional
    public DayTemplate update(Actor actor, Long id, String name, String description) {
        DayTemplate template = templates.getOrThrow(id);
        String cleanName = cleanName(name);
        requireNameFree(cleanName, id);
        template.setName(cleanName);
        template.setDescription(cleanDescription(description));
        templates.save(template);
        audit.entry(actor, "DAY_TEMPLATE_UPDATED").entity("day_template", id)
                .summary("Changed the day template " + cleanName).record();
        return template;
    }

    /**
     * Deletes a template; plans already made from it are unaffected. Records {@code DAY_TEMPLATE_DELETED}.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such template
     */
    @Transactional
    public void delete(Actor actor, Long id) {
        DayTemplate template = templates.getOrThrow(id);
        templates.deleteById(id);
        audit.entry(actor, "DAY_TEMPLATE_DELETED").entity("day_template", id)
                .summary("Deleted the day template " + template.getName()).record();
    }

    /**
     * Replaces the event's whole day plan with a copy of the template, putting each group's racing classes onto the
     * event's classes of those racing classes, and records {@code DAY_TEMPLATE_APPLIED}. Classes the event enters
     * that no group holds are left for the official to place; the plan's own checks list them.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) for an unknown event or template
     * @param onlyIfEmpty refuse when the event already has a plan, checked in this same transaction, so a caller that
     *                    must never overwrite someone's plan (the RaceHub import) cannot race another official
     * @throws IllegalArgumentException (HTTP 400) when the copied plan breaks a plan rule
     * @throws StateConflictException (HTTP 409) when {@code onlyIfEmpty} is set and the event already has a plan
     */
    @Transactional
    public Applied apply(Actor actor, Long eventId, Long templateId, boolean onlyIfEmpty) {
        DayTemplate template = templates.getOrThrow(templateId);
        if (onlyIfEmpty && !plans.get(eventId).days().isEmpty()) {
            throw new StateConflictException("This event already has a day plan");
        }
        Map<Long, List<Long>> eventClassesByRacingClass = new HashMap<>();
        for (EventClassRef ref : eventClasses.findRefsByEventId(eventId)) {
            eventClassesByRacingClass.computeIfAbsent(ref.racingClassId(), k -> new ArrayList<>()).add(ref.id());
        }
        // Plan dates the event already has are kept by day number, since a template carries none
        Map<Integer, String> existingDates = new HashMap<>();
        for (DayPlanView.Day old : plans.get(eventId).days()) {
            existingDates.put(old.plan().getDayNumber(), old.plan().getPlanDate());
        }
        Set<Long> missingRacingClasses = new LinkedHashSet<>();
        List<DayPlanSpec.Day> days = new ArrayList<>();
        int dayNumber = 1;
        for (DayTemplateBody.Day day : template.getBody().days()) {
            List<DayPlanSpec.Span> spans = new ArrayList<>();
            for (DayTemplateBody.Span span : day.spans()) {
                List<DayPlanSpec.Group> groups = new ArrayList<>();
                // An event class goes to the first group that claims its racing class, as a class is in one group per span
                Set<Long> used = new LinkedHashSet<>();
                for (DayTemplateBody.Group g : span.groups()) {
                    Set<Long> ids = new LinkedHashSet<>();
                    for (Long racingClassId : g.racingClassIds()) {
                        List<Long> found = eventClassesByRacingClass.get(racingClassId);
                        if (found == null) {
                            missingRacingClasses.add(racingClassId);
                        } else {
                            for (Long eventClassId : found) {
                                if (used.add(eventClassId)) {
                                    ids.add(eventClassId);
                                }
                            }
                        }
                    }
                    groups.add(new DayPlanSpec.Group(g.name(), g.rounds(), g.mixClasses(), List.copyOf(ids), g.rules()));
                }
                spans.add(new DayPlanSpec.Span(span.type(), span.name(), span.windowMinutes(), span.gapSeconds(),
                        span.interlaced(), span.autoAdvance(), span.countEarlierDays(),
                        span.heatMinutes(), span.startType(), span.seedsQualifying(), groups, span.autoLength()));
            }
            days.add(new DayPlanSpec.Day(existingDates.get(dayNumber++), day.startMinute(), spans));
        }
        DayPlanView plan = plans.replace(eventId, new DayPlanSpec(days));
        audit.entry(actor, "DAY_TEMPLATE_APPLIED").entity("day_template", templateId).event(eventId)
                .summary("Started the day plan from the day template " + template.getName()).record();
        return new Applied(plan, missingRacingClasses.size());
    }

    /**
     * Puts the event's classes that no group of its plan holds, such as classes an import just added, into the plan
     * groups the template gives them (#884). For each such class, in every span where the template's span of the same
     * day, position and type has a group holding the class's racing class, the class joins the plan's group of the
     * same name (compared ignoring case) in that span. A class that already sits in some group is never moved, a
     * group the plan no longer has is not recreated, and what is left unplaced stays in the planner's "needs a group"
     * list. The plan is rewritten through {@link DayPlanService#replace}, so rounds keep their span links. Records
     * {@code DAY_TEMPLATE_CLASSES_PLACED} when it placed anything.
     *
     * @return how many classes were put into at least one group, and how many were left without a group
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) for an unknown event or template
     * @throws IllegalArgumentException (HTTP 400) when the rewritten plan breaks a plan rule
     */
    @Transactional
    public Placed placeNewClasses(Actor actor, Long eventId, Long templateId) {
        DayTemplate template = templates.getOrThrow(templateId);
        DayPlanView plan = plans.get(eventId);
        Set<Long> grouped = new LinkedHashSet<>();
        plan.days().forEach(d -> d.spans().forEach(s -> s.groups().forEach(g -> grouped.addAll(g.eventClassIds()))));
        Map<Long, Long> racingClassByEventClass = new HashMap<>();
        for (EventClassRef ref : eventClasses.findRefsByEventId(eventId)) {
            if (!grouped.contains(ref.id())) {
                racingClassByEventClass.put(ref.id(), ref.racingClassId());
            }
        }
        if (plan.days().isEmpty() || racingClassByEventClass.isEmpty()) {
            return new Placed(0, racingClassByEventClass.size());
        }
        Set<Long> placed = new LinkedHashSet<>();
        List<DayPlanSpec.Day> days = new ArrayList<>();
        for (int d = 0; d < plan.days().size(); d++) {
            DayPlanView.Day day = plan.days().get(d);
            DayTemplateBody.Day templateDay = d < template.getBody().days().size() ? template.getBody().days().get(d) : null;
            List<DayPlanSpec.Span> spans = new ArrayList<>();
            for (int s = 0; s < day.spans().size(); s++) {
                DayPlanView.Span span = day.spans().get(s);
                DayTemplateBody.Span templateSpan = templateDay != null && s < templateDay.spans().size()
                        && templateDay.spans().get(s).type() == span.span().getSpanType() ? templateDay.spans().get(s) : null;
                List<DayPlanSpec.Group> groups = new ArrayList<>();
                // A class joins one group per span, whatever the template says
                Set<Long> placedInSpan = new LinkedHashSet<>();
                for (DayPlanView.Group g : span.groups()) {
                    List<Long> ids = new ArrayList<>(g.eventClassIds());
                    if (templateSpan != null) {
                        for (DayTemplateBody.Group tg : templateSpan.groups()) {
                            if (!tg.name().equalsIgnoreCase(g.group().getName())) {
                                continue;
                            }
                            racingClassByEventClass.forEach((eventClassId, racingClassId) -> {
                                if (tg.racingClassIds().contains(racingClassId) && placedInSpan.add(eventClassId)) {
                                    ids.add(eventClassId);
                                    placed.add(eventClassId);
                                }
                            });
                        }
                    }
                    groups.add(new DayPlanSpec.Group(g.group().getName(), g.group().getRounds(), g.group().isMixClasses(),
                            ids, g.group().getRules()));
                }
                var sp = span.span();
                spans.add(new DayPlanSpec.Span(sp.getSpanType(), sp.getName(), sp.getWindowMinutes(), sp.getGapSeconds(),
                        sp.isInterlaced(), sp.isAutoAdvance(), sp.isCountEarlierDays(), sp.getHeatMinutes(),
                        sp.getStartType(), sp.isSeedsQualifying(), groups, sp.isAutoLength()));
            }
            days.add(new DayPlanSpec.Day(day.plan().getPlanDate(), day.plan().getStartMinute(), spans));
        }
        if (!placed.isEmpty()) {
            plans.replace(eventId, new DayPlanSpec(days));
            audit.entry(actor, "DAY_TEMPLATE_CLASSES_PLACED").entity("day_template", templateId).event(eventId)
                    .summary("Put " + placed.size() + " new class(es) into the plan's groups from the day template "
                            + template.getName()).record();
        }
        return new Placed(placed.size(), racingClassByEventClass.size() - placed.size());
    }

    private void requireNameFree(String name, Long exceptId) {
        templates.findByNameIgnoreCase(name).filter(t -> !t.getId().equals(exceptId)).ifPresent(t -> {
            throw new StateConflictException("A day template called " + t.getName() + " already exists");
        });
    }

    private static String cleanName(String name) {
        String clean = name == null ? "" : name.strip();
        if (clean.isEmpty() || clean.length() > MAX_NAME) {
            throw new IllegalArgumentException("A day template needs a name of up to " + MAX_NAME + " characters");
        }
        return clean;
    }

    private static String cleanDescription(String description) {
        String clean = description == null ? "" : description.strip();
        if (clean.length() > MAX_DESCRIPTION) {
            throw new IllegalArgumentException("A description can be up to " + MAX_DESCRIPTION + " characters");
        }
        return clean.isEmpty() ? null : clean;
    }
}
