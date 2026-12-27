package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository.EventClassRef;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Stores and checks an event's day plan (#870). The plan is additive to the old per-class formats: nothing here
 * changes how a race runs yet.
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
    private final RaceFormatService raceFormats;
    private final RoundRepository rounds;
    private final RaceRepository races;
    private final AuditService audit;

    public DayPlanService(DayPlanRepository plans, DaySpanRepository spans, DayClassGroupRepository groups,
                          EventRepository events, EventClassRepository eventClasses, RaceFormatService raceFormats,
                          RoundRepository rounds, RaceRepository races, AuditService audit) {
        this.plans = plans;
        this.spans = spans;
        this.groups = groups;
        this.events = events;
        this.eventClasses = eventClasses;
        this.raceFormats = raceFormats;
        this.rounds = rounds;
        this.races = races;
        this.audit = audit;
    }

    /**
     * The event's plan, with no days when none has been made.
     *
     * @throws EntityNotFoundException (HTTP 404) when there is no such event
     */
    @ReadTransaction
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
        return new DayPlanView(eventId, days, classFormats(eventId, days));
    }

    /**
     * The format each of the event's classes runs to: snapshot with override, and the first rules a group holds for
     * the class in place of that (the plan before class formats were edited here). Saving the plan writes these onto
     * the classes and the groups lose their rules, so group rules are copied across once.
     */
    private Map<Long, RaceFormatConfig> classFormats(Long eventId, List<DayPlanView.Day> days) {
        Map<Long, RaceFormatConfig> formats = new HashMap<>();
        for (DayPlanView.Day day : days) {
            for (DayPlanView.Span span : day.spans()) {
                for (DayPlanView.Group group : span.groups()) {
                    if (group.group().getRules() != null) {
                        group.eventClassIds().forEach(id -> formats.putIfAbsent(id, group.group().getRules()));
                    }
                }
            }
        }
        for (var ec : eventClasses.findByEventId(eventId)) {
            if (!formats.containsKey(ec.getId()) && ec.getConfigSnapshot() != null) {
                formats.put(ec.getId(), raceFormats.getEffectiveConfig(ec));
            }
        }
        return formats;
    }

    /**
     * Gives each listed class the format the plan says, as its own snapshot with no override, since the planner edits
     * the class's format directly. The class keeps its link to the template it was copied from, so the event's class
     * list still says it differs and can take the template's settings again. A class whose format is unchanged is left
     * alone. Rules still
     * held by a group are copied to a class the plan lists no format for, then the groups are saved without them.
     *
     * @throws IllegalArgumentException (HTTP 400) when a class is not in the event or the format is invalid
     * @throws StateConflictException (HTTP 409) when races exist for a class whose format would change
     */
    private void applyClassFormats(Actor actor, Long eventId, DayPlanSpec spec) {
        Map<Long, RaceFormatConfig> wanted = new HashMap<>(spec.classFormats());
        for (Long id : spec.classFormats().keySet()) {
            if (eventClasses.findById(id).filter(ec -> eventId.equals(ec.getEventId())).isEmpty()) {
                throw new IllegalArgumentException("Class " + id + " is not in this event");
            }
        }
        for (DayPlanSpec.Day day : spec.days()) {
            for (DayPlanSpec.Span span : day.spans()) {
                for (DayPlanSpec.Group group : span.groups()) {
                    if (group.rules() == null) {
                        continue;
                    }
                    for (Long id : group.eventClassIds()) {
                        RaceFormatConfig earlier = wanted.putIfAbsent(id, group.rules());
                        if (earlier != null && !earlier.equals(group.rules()) && !spec.classFormats().containsKey(id)) {
                            throw new IllegalArgumentException("A class is in two groups with different rules. "
                                    + "A class runs to one format, so give both groups the same rules");
                        }
                    }
                }
            }
        }
        for (var ec : eventClasses.findByEventId(eventId)) {
            RaceFormatConfig config = wanted.get(ec.getId());
            if (config == null) {
                continue;
            }
            RaceFormatConfig current = ec.getConfigSnapshot() == null ? null : raceFormats.getEffectiveConfig(ec);
            if (config.equals(current)) {
                continue;
            }
            RaceFormatConfig checked = raceFormats.checked(config);
            if (races.existsByEventClassId(ec.getId())) {
                throw new StateConflictException("Races have been made for a class whose format changed. "
                        + "Delete the event's run order before changing its format");
            }
            Map<String, Object> before = new java.util.LinkedHashMap<>();
            before.put("snapshot", ec.getConfigSnapshot());
            before.put("override", ec.getConfigOverride());
            before.put("templateId", ec.getTemplateId());
            ec.setConfigSnapshot(checked);
            ec.setConfigOverride(null);
            eventClasses.save(ec);
            if (actor != null) {
                audit.entry(actor, "EVENT_CLASS_FORMAT_CHANGED").entity("event_class", ec.getId()).event(eventId)
                        .summary("Changed a class's race format from the day plan")
                        .before(before).after(checked).record();
            }
        }
    }

    /**
     * Replaces the event's whole plan with {@code spec}: the old days, spans and groups are deleted and the new ones
     * written, in one transaction, so a refused plan leaves the old one in place. A round already made from a span keeps
     * its link to the new span of the same type, in the same place of the same day, holding the same classes, so
     * saving the plan during the day does not cut heats off from their span. A round whose span moved, changed type
     * or lost classes is left unlinked rather than tied to a different span.
     *
     * @throws IllegalArgumentException (HTTP 400) when the spec breaks a rule listed on the class
     * @throws EntityNotFoundException (HTTP 404) when there is no such event
     */
    @Transactional
    public DayPlanView replace(Long eventId, DayPlanSpec spec) {
        return replace(null, eventId, spec);
    }

    /**
     * As {@link #replace(Long, DayPlanSpec)}, recording an {@code EVENT_CLASS_FORMAT_CHANGED} audit row (with the old
     * snapshot, override and template) for each class whose format the plan changed. {@code actor} may be null for
     * code that saves a plan with no one signed in, in which case no row is written.
     *
     * @throws IllegalArgumentException (HTTP 400) when the spec breaks a rule or names a class of another event
     * @throws StateConflictException (HTTP 409) when a class whose format would change already has races
     * @throws EntityNotFoundException (HTTP 404) when there is no such event
     */
    @Transactional
    public DayPlanView replace(Actor actor, Long eventId, DayPlanSpec spec) {
        events.requireExists(eventId);
        Set<Long> eventClassIds = new HashSet<>();
        for (EventClassRef ref : eventClasses.findRefsByEventId(eventId)) {
            eventClassIds.add(ref.id());
        }
        validate(spec, eventClassIds);
        applyClassFormats(actor, eventId, spec);

        // Deleting a span unlinks the rounds made from it, so note what each span was to relink its rounds below
        Map<Long, String> oldSpanSlots = new HashMap<>();
        Map<Long, Set<Long>> oldSpanClasses = new HashMap<>();
        for (DayPlanView.Day oldDay : get(eventId).days()) {
            int oldPosition = 0;
            for (DayPlanView.Span oldSpan : oldDay.spans()) {
                Set<Long> oldClasses = new TreeSet<>();
                oldSpan.groups().forEach(g -> oldClasses.addAll(g.eventClassIds()));
                oldSpanClasses.put(oldSpan.span().getId(), oldClasses);
                oldSpanSlots.put(oldSpan.span().getId(),
                        slot(oldDay.plan().getDayNumber(), oldPosition++, oldSpan.span().getSpanType(), oldClasses));
            }
        }
        List<Round> linkedRounds = rounds.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .filter(r -> r.getDaySpanId() != null && oldSpanSlots.containsKey(r.getDaySpanId())).toList();
        Map<String, Long> newSpanBySlot = new HashMap<>();
        Map<String, Long> newSpanByPlace = new HashMap<>();
        Map<Long, Set<Long>> newSpanClasses = new HashMap<>();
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
                span.setHeatMinutes(s.heatMinutes());
                span.setStartType(s.startType());
                // Only a seeded practice span can be a timed one; every other type keeps the default
                span.setSeedsQualifying(s.type() != SpanType.SEEDED_PRACTICE || s.seedsQualifying());
                span.setAutoLength(s.autoLength() && s.type().holdsGroups());
                spans.save(span);
                int groupPosition = 0;
                for (DayPlanSpec.Group g : s.groups()) {
                    DayClassGroup group = new DayClassGroup();
                    group.setSpanId(span.getId());
                    group.setPosition(groupPosition++);
                    group.setName(g.name());
                    group.setRounds(g.rounds());
                    group.setMixClasses(g.mixClasses());
                    // The class carries the format now (applyClassFormats), so a group keeps no rules of its own
                    group.setRules(null);
                    groups.save(group);
                    groups.replaceClasses(group.getId(), span.getId(), g.eventClassIds());
                }
                Set<Long> newClasses = new TreeSet<>();
                s.groups().forEach(g -> newClasses.addAll(g.eventClassIds()));
                newSpanByPlace.put(slot(plan.getDayNumber(), span.getPosition(), span.getSpanType(), Set.of()), span.getId());
                newSpanClasses.put(span.getId(), newClasses);
                newSpanBySlot.put(slot(plan.getDayNumber(), span.getPosition(), span.getSpanType(), newClasses),
                        span.getId());
            }
        }
        // A round keeps its span when the plan still has the same span: same day, place and type, with the same classes or more
        for (Round round : linkedRounds) {
            String oldSlot = oldSpanSlots.get(round.getDaySpanId());
            Long relinked = newSpanBySlot.get(oldSlot);
            if (relinked == null) {
                // The same place and type that only gained classes (an import added one) is still the same span
                Long sameplace = newSpanByPlace.get(oldSlot.substring(0, oldSlot.indexOf('['))
                        + "[]");
                if (sameplace != null && newSpanClasses.get(sameplace).containsAll(oldSpanClasses.get(round.getDaySpanId()))) {
                    relinked = sameplace;
                }
            }
            if (relinked != null) {
                round.setDaySpanId(relinked);
                rounds.save(round);
            }
        }
        return get(eventId);
    }

    /** What identifies a span across a save: its day, place in the day, type and the classes its groups hold. */
    private static String slot(int dayNumber, int position, SpanType type, Set<Long> classes) {
        return dayNumber + "/" + position + "/" + type + "/" + classes;
    }

    /**
     * What is still missing from the plan before heats can be made from it, in words for the planner's checks line:
     * no qualifying or finals span, or an entered class that no qualifying span, or no finals span, holds in a
     * group (a heats-only class needs no finals span, judged by its own format, not a group's rules). A class needs one span of each kind, not one on every day, so a class can run on one day only.
     * Empty when the plan is complete.
     */
    @ReadTransaction
    public List<String> problems(Long eventId) {
        DayPlanView view = get(eventId);
        List<String> problems = new ArrayList<>();
        boolean hasQualifying = false;
        boolean hasFinals = false;
        Set<Long> entered = new HashSet<>();
        eventClasses.findRefsByEventId(eventId).forEach(ref -> entered.add(ref.id()));
        // A heats-only class (Reedy Invitational, #955) has no finals, so no finals span has to hold it
        Set<Long> heatsOnly = entered.stream()
                .filter(id -> eventClasses.findById(id).map(raceFormats::heatsOnly).orElse(false))
                .collect(Collectors.toSet());
        Set<Long> inQualifying = new HashSet<>();
        Set<Long> inFinals = new HashSet<>();
        for (DayPlanView.Day day : view.days()) {
            for (DayPlanView.Span span : day.spans()) {
                SpanType type = span.span().getSpanType();
                if (type != SpanType.QUALIFYING && type != SpanType.FINALS) {
                    continue;
                }
                hasQualifying |= type == SpanType.QUALIFYING;
                hasFinals |= type == SpanType.FINALS;
                span.groups().forEach(g -> (type == SpanType.QUALIFYING ? inQualifying : inFinals)
                        .addAll(g.eventClassIds()));
            }
        }
        // A class may run its qualifying or finals on one day only, so it needs a group in one span of each kind
        for (SpanType type : List.of(SpanType.QUALIFYING, SpanType.FINALS)) {
            Set<Long> grouped = type == SpanType.QUALIFYING ? inQualifying : inFinals;
            int missing = (int) entered.stream().filter(id -> !grouped.contains(id))
                    .filter(id -> type == SpanType.QUALIFYING || !heatsOnly.contains(id)).count();
            if (missing > 0 && (type == SpanType.QUALIFYING ? hasQualifying : hasFinals)) {
                problems.add(missing + (missing == 1 ? " class is" : " classes are") + " not in a group in any "
                        + type.name().toLowerCase(Locale.ROOT) + " span");
            }
        }
        Map<Long, RaceFormatConfig> rulesOfClass = new HashMap<>();
        Set<Long> clashing = new HashSet<>();
        for (DayPlanView.Day day : view.days()) {
            for (DayPlanView.Span span : day.spans()) {
                for (DayPlanView.Group group : span.groups()) {
                    RaceFormatConfig rules = group.group().getRules();
                    if (rules == null) {
                        continue;
                    }
                    for (Long classId : group.eventClassIds()) {
                        RaceFormatConfig earlier = rulesOfClass.putIfAbsent(classId, rules);
                        if (earlier != null && !earlier.equals(rules)) {
                            clashing.add(classId);
                        }
                    }
                }
            }
        }
        if (!clashing.isEmpty()) {
            problems.add(clashing.size() + (clashing.size() == 1 ? " class is" : " classes are")
                    + " in more than one group with different rules; a class runs to one set of rules");
        }
        if (!hasQualifying) {
            problems.add("The plan has no qualifying span");
        }
        if (!hasFinals && (entered.isEmpty() || heatsOnly.size() < entered.size())) {
            problems.add("The plan has no finals span");
        }
        return problems;
    }

    private static final int MAX_DAYS = 14;
    private static final int MAX_SPANS = 40;
    private static final int MAX_GROUPS = 12;
    private static final int MAX_MINUTES = 24 * 60;
    private static final int MAX_NAME = 80;
    private static final int MAX_HEAT_MINUTES = 240;

    private static void validate(DayPlanSpec spec, Set<Long> eventClassIds) {
        if (spec == null || spec.days() == null || spec.days().size() > MAX_DAYS) {
            throw new IllegalArgumentException("A day plan needs its days, at most " + MAX_DAYS);
        }
        for (DayPlanSpec.Day day : spec.days()) {
            if (day == null || day.spans() == null || day.spans().size() > MAX_SPANS) {
                throw new IllegalArgumentException("A day needs its spans, at most " + MAX_SPANS);
            }
            if (day.startMinute() < 0 || day.startMinute() > 1439) {
                throw new IllegalArgumentException("A day must start between 00:00 and 23:59");
            }
            if (day.planDate() != null) {
                LocalDate.parse(day.planDate());
            }
            for (DayPlanSpec.Span span : day.spans()) {
                if (span == null || span.type() == null) {
                    throw new IllegalArgumentException("A span needs a type");
                }
                if (span.windowMinutes() < 0 || span.windowMinutes() > MAX_MINUTES || span.gapSeconds() < 0
                        || span.gapSeconds() > 3600) {
                    throw new IllegalArgumentException("A span's length or gap is out of range");
                }
                if (span.name() != null && span.name().length() > MAX_NAME) {
                    throw new IllegalArgumentException("A span name is too long");
                }
                if ((span.heatMinutes() != null || span.startType() != null) && !span.type().isPractice()) {
                    throw new IllegalArgumentException("Only a practice span can set its own heat length or start");
                }
                if (span.heatMinutes() != null && (span.heatMinutes() < 1 || span.heatMinutes() > MAX_HEAT_MINUTES)) {
                    throw new IllegalArgumentException("A heat is from 1 to " + MAX_HEAT_MINUTES + " minutes");
                }
                List<DayPlanSpec.Group> spanGroups = span.groups() == null ? List.of() : span.groups();
                if (!span.type().holdsGroups() && !spanGroups.isEmpty()) {
                    throw new IllegalArgumentException("A break cannot hold class groups");
                }
                if (spanGroups.size() > MAX_GROUPS) {
                    throw new IllegalArgumentException("A span holds at most " + MAX_GROUPS + " class groups");
                }
                Set<Long> seen = new HashSet<>();
                for (DayPlanSpec.Group group : spanGroups) {
                    if (group == null || group.name() == null || group.name().isBlank()
                            || group.name().length() > MAX_NAME) {
                        throw new IllegalArgumentException("A class group needs a name of up to " + MAX_NAME);
                    }
                    if (group.rounds() < 1 || group.rounds() > SpanRounds.MAX_GROUP_ROUNDS) {
                        throw new IllegalArgumentException("A class group runs 1 to 10 rounds");
                    }
                    for (Long eventClassId : group.eventClassIds() == null ? List.<Long>of() : group.eventClassIds()) {
                        if (eventClassId == null || !eventClassIds.contains(eventClassId)) {
                            throw new IllegalArgumentException(
                                    "Class " + eventClassId + " is not entered in this event");
                        }
                        if (!seen.add(eventClassId)) {
                            throw new IllegalArgumentException("Class " + eventClassId
                                    + " is listed twice in the " + span.type().name().toLowerCase(Locale.ROOT)
                                    + " span; a class belongs to one group per span");
                        }
                    }
                }
            }
        }
    }
}
