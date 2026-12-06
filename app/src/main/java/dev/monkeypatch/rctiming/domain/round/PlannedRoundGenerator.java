package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanView;
import dev.monkeypatch.rctiming.domain.dayplan.HeatOrdering;
import dev.monkeypatch.rctiming.domain.dayplan.SpanRounds;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.ShikabaneConfig;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundStatus;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.round.dto.RoundGenerationRequest.ClassFinalsConfig;
import dev.monkeypatch.rctiming.query.championship.ChampionshipSeedingQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Makes an event's practice and qualifying heats, and its empty finals, from its saved day plan instead of the
 * old per-class formats
 * (#872). It is a separate path beside {@link RoundGeneratorService}, used by the day planner, and leaves the old generator
 * alone. A group's classes share its rules but each races its own heats
 * and has its own result, unless the group is marked to race together. A group's rules are copied onto its
 * classes' formats when heats are made, because race control, scoring and finals read the class's format. Not yet
 * carried over: the Shikabane random first draw.
 *
 * <p>Each seeded practice or qualifying span becomes rounds. Each class's drivers (every confirmed entry) are dealt
 * into heats by the same championship-seeded snake draft the old generator uses, and the heats repeat for the group's
 * {@code rounds}, unless the class's format rotates its qualifying heats ({@link RotatingHeats}, #953), when every
 * round is planned up front. A group marked to race together deals all its classes into shared heats instead, recorded against
 * the group's first class; each driver keeps their own class through their entry. Inside a round the heats run in the
 * order the span's interlaced switch gives ({@link HeatOrdering}). Free practice, one-off races and breaks make
 * no heats here, and a finals span makes only the empty finals (the old generator's, via {@link FinalsRoundWriter}).
 * A class whose finals are planned in several spans, on one day or several, still gets one set of finals: they are made
 * once, in plan order, and fill the first span until its time is used and then the next.
 *
 * <p>Runs in the caller's write transaction. Heat sizes are fixed by the caller for now; the planner screen will
 * supply them.
 */
@Service
@Transactional
public class PlannedRoundGenerator {

    private final DayPlanService dayPlans;
    private final RoundRepository roundRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final EntryRepository entryRepository;
    private final EventClassRepository eventClassRepository;
    private final RaceFormatService raceFormatService;
    private final ChampionshipSeedingQuery championshipSeeding;
    private final FinalsRoundWriter finalsWriter;
    private final CompetitorRepository competitorRepository;

    public PlannedRoundGenerator(DayPlanService dayPlans, RoundRepository roundRepository,
                                 RaceRepository raceRepository, RaceEntryRepository raceEntryRepository,
                                 EntryRepository entryRepository, EventClassRepository eventClassRepository,
                                 RaceFormatService raceFormatService, ChampionshipSeedingQuery championshipSeeding,
                                 FinalsRoundWriter finalsWriter, CompetitorRepository competitorRepository) {
        this.dayPlans = dayPlans;
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.entryRepository = entryRepository;
        this.eventClassRepository = eventClassRepository;
        this.raceFormatService = raceFormatService;
        this.championshipSeeding = championshipSeeding;
        this.finalsWriter = finalsWriter;
        this.competitorRepository = competitorRepository;
    }

    /**
     * Writes the rounds, races and race entries for every practice and qualifying span of the event's plan, and the
     * empty finals of every finals span (grids are seeded after qualifying, as for the old generator).
     *
     * @param eventId        the event whose plan to use; the caller checks it exists and records the audit entry
     * @param maxCarsPerHeat most cars in a heat; a group is split into enough heats to stay at or under this. Null
     *                       lets each class use the most cars per heat set on its own format (#869)
     * @param minCarsPerHeat fewest cars worth a heat of their own: a group splits in two once it has this many for each
     * @return the number of races made
     * @throws IllegalArgumentException (HTTP 400) when a heat size is below 1
     * @throws StateConflictException (HTTP 409) when the event already has a run order, has no plan, or no group
     *                                of a practice or qualifying span has a confirmed driver
     */
    public int generate(Long eventId, Integer maxCarsPerHeat, int minCarsPerHeat) {
        return generate(eventId, maxCarsPerHeat, minCarsPerHeat, List.of());
    }

    /**
     * As {@link #generate(Long, Integer, int)}, but a group's heats are the line-ups the official arranged on the
     * review screen instead of the dealt ones.
     *
     * @param lineups the heats to use for the groups they name, matched by span and group class; a group not named
     *                keeps its dealt heats. A heat left empty is dropped and the rest renumbered. The heat size limits
     *                are not applied to them: the official's arrangement is the override
     * @throws IllegalArgumentException (HTTP 400) when a line-up lists a driver twice
     * @throws StateConflictException (HTTP 409) when a line-up no longer holds exactly the drivers the group would
     *                                be dealt, or names a group the plan no longer has, because the plan or entries
     *                                changed since the review
     */
    public int generate(Long eventId, Integer maxCarsPerHeat, int minCarsPerHeat, List<HeatLineup> lineups) {
        if ((maxCarsPerHeat != null && maxCarsPerHeat < 1) || minCarsPerHeat < 1) {
            throw new IllegalArgumentException("Heat sizes must be at least 1 car");
        }
        if (roundRepository.existsByEventId(eventId)) {
            throw new StateConflictException("Run order already generated for event " + eventId);
        }
        DayPlanView plan = dayPlans.get(eventId);
        if (plan.days().isEmpty()) {
            throw new StateConflictException("This event has no day plan yet");
        }
        // Work everything out first, so a refused plan writes nothing
        List<Step> steps = new ArrayList<>();
        // The finals spans each class sits in, in plan order: one set of finals runs across them
        Map<Long, List<FinalsRoundWriter.SpanWindow>> finalsSpansOfClass = new LinkedHashMap<>();
        Map<Long, ClassFinalsConfig> finalsOverrides = new HashMap<>();
        List<SpanHeats> spans = new ArrayList<>();
        List<HeatLineup> unused = new ArrayList<>(lineups);
        for (DayPlanView.Day day : plan.days()) {
            for (DayPlanView.Span span : day.spans()) {
                if (span.span().getSpanType() == SpanType.FINALS) {
                    FinalsSpan finals = finalsFor(span);
                    for (Long classId : finals.classIds()) {
                        finalsSpansOfClass.computeIfAbsent(classId, k -> new ArrayList<>())
                                .add(new FinalsRoundWriter.SpanWindow(span.span().getId(),
                                        span.span().getWindowMinutes() * 60_000L, span.span().getGapSeconds() * 1000L));
                        // The first span that names a class's finals count wins
                        finals.overrides().stream().filter(o -> o.eventClassId().equals(classId)).findFirst()
                                .ifPresent(o -> finalsOverrides.putIfAbsent(classId, o));
                    }
                    if (!finals.classIds().isEmpty()) {
                        steps.add(finals);
                    }
                    continue;
                }
                RoundType type = roundType(span.span().getSpanType());
                if (type == null) {
                    continue;
                }
                List<GroupHeats> groups = withLineups(span.span().getId(),
                        heatsFor(eventId, span, maxCarsPerHeat, minCarsPerHeat), unused);
                if (!groups.isEmpty()) {
                    SpanHeats heats = new SpanHeats(span.span().getId(), type, span.span().isInterlaced(), groups);
                    spans.add(heats);
                    steps.add(heats);
                }
            }
        }
        if (!unused.isEmpty()) {
            throw new StateConflictException("A heat line-up names a group the plan no longer has, or names one twice. "
                    + "Review the heats again before generating");
        }
        if (spans.isEmpty()) {
            throw new StateConflictException("No drivers are entered in any class of a practice or qualifying "
                    + "span, so there is nothing to generate heats for");
        }
        applyGroupRules(plan);
        // The finals of every class are worked out together, so classes share each span's time and run a round of
        // finals each before any starts the next. Loaded now, after applyGroupRules saved the classes, so the finals
        // follow the group's rules and saving a class here cannot write its old format back
        List<EventClass> finalsClasses = finalsSpansOfClass.keySet().stream()
                .map(id -> eventClassRepository.findById(id).orElseThrow()).toList();
        List<FinalsRoundWriter.Slot> finalsSlots = finalsClasses.isEmpty() ? List.of()
                : finalsWriter.plan(eventId, finalsClasses, List.copyOf(finalsOverrides.values()),
                        finalsSpansOfClass.entrySet().stream()
                                .collect(Collectors.toMap(Map.Entry::getKey, e -> List.copyOf(e.getValue()))));
        Map<RoundType, Integer> roundNumbers = new EnumMap<>(RoundType.class);
        int sequence = 1;
        int races = 0;
        for (Step step : steps) {
            if (step instanceof FinalsSpan finals) {
                // Each finals round goes in the span the plan gave it, so a later day's finals come after that day's
                // earlier spans in the run order
                List<FinalsRoundWriter.Slot> here = finalsSlots.stream()
                        .filter(slot -> finals.spanId().equals(slot.spanId())).toList();
                sequence = finalsWriter.persist(eventId, here, sequence);
                races += here.stream().mapToInt(FinalsRoundWriter.Slot::legs).sum();
                continue;
            }
            SpanHeats span = (SpanHeats) step;
            int mostRounds = span.groups().stream().mapToInt(GroupHeats::rounds).max().orElse(0);
            for (int r = 1; r <= mostRounds; r++) {
                int roundNumber = roundNumbers.merge(span.type(), 1, Integer::sum);
                // The first round of every span starts in car number order; later rounds follow the previous finish
                races += persistRound(eventId, span, roundNumber, sequence++, r);
            }
        }
        return races;
    }

    /**
     * One group's heats as arranged by an official on the review screen: the entry ids of each heat in car order, for
     * the group of {@code spanId} whose heats are recorded against {@code eventClassId}.
     */
    public record HeatLineup(Long spanId, Long eventClassId, List<List<Long>> heats) {}

    /**
     * Swaps in the official's line-up for each group that has one, after checking it is the same drivers, and takes
     * each line-up it used out of {@code unused}.
     */
    private List<GroupHeats> withLineups(Long spanId, List<GroupHeats> groups, List<HeatLineup> unused) {
        List<GroupHeats> out = new ArrayList<>();
        for (GroupHeats group : groups) {
            HeatLineup lineup = unused.stream()
                    .filter(l -> spanId.equals(l.spanId()) && group.representative().getId().equals(l.eventClassId()))
                    .findFirst().orElse(null);
            if (lineup == null) {
                out.add(group);
                continue;
            }
            List<Long> dealt = group.heats().stream().flatMap(List::stream).sorted().toList();
            List<Long> arranged = lineup.heats().stream().flatMap(List::stream).sorted().toList();
            if (arranged.stream().distinct().count() != arranged.size()) {
                throw new IllegalArgumentException("A driver is in more than one heat of a line-up");
            }
            if (!dealt.equals(arranged)) {
                throw new StateConflictException("The entries changed since the heats were reviewed. "
                        + "Review the heats again before generating");
            }
            unused.remove(lineup);
            List<List<Long>> arrangedHeats = lineup.heats().stream().filter(heat -> !heat.isEmpty())
                    .map(List::copyOf).toList();
            out.add(new GroupHeats(group.representative(), group.eventClassIds(), group.startType(), group.rounds(),
                    arrangedHeats, group.rotated() == null ? null : RotatingHeats.planFrom(arrangedHeats, group.rounds())));
        }
        return out;
    }

    /**
     * Works out what {@link #generate} would make, without writing anything, for the planner's review screen (#885):
     * for each heat span the heats of each group with their car counts, for each finals span the classes that will
     * have finals, and the things worth a look before creating them. Unlike {@code generate} it does not refuse an
     * event that already has a run order (the screen offers Replace then) or one with no driver anywhere.
     *
     * <p>Read only: it saves nothing and does not copy group rules onto classes. It joins the caller's transaction,
     * which is a read-pool one when it comes through {@code EventRunOrderService.previewFromPlan}.
     *
     * @param eventId        the event whose saved plan to use
     * @param maxCarsPerHeat as for {@link #generate}
     * @param minCarsPerHeat as for {@link #generate}
     * @throws IllegalArgumentException (HTTP 400) when a heat size is below 1
     * @throws StateConflictException (HTTP 409) when the event has no plan, or a mixed group has a driver in two classes
     */
    public Preview preview(Long eventId, Integer maxCarsPerHeat, int minCarsPerHeat) {
        if ((maxCarsPerHeat != null && maxCarsPerHeat < 1) || minCarsPerHeat < 1) {
            throw new IllegalArgumentException("Heat sizes must be at least 1 car");
        }
        DayPlanView plan = dayPlans.get(eventId);
        if (plan.days().isEmpty()) {
            throw new StateConflictException("This event has no day plan yet");
        }
        List<SpanPreview> spans = new ArrayList<>();
        List<Check> checks = new ArrayList<>();
        for (DayPlanView.Day day : plan.days()) {
            for (DayPlanView.Span span : day.spans()) {
                Long spanId = span.span().getId();
                if (span.span().getSpanType() == SpanType.FINALS) {
                    List<Long> classIds = finalsFor(span).classIds();
                    if (!classIds.isEmpty()) {
                        spans.add(new SpanPreview(spanId, List.of(new GroupPreview(null, classIds, 0, null, List.of(), List.of()))));
                    }
                    continue;
                }
                if (roundType(span.span().getSpanType()) == null) {
                    continue;
                }
                List<GroupPreview> groups = new ArrayList<>();
                for (GroupHeats heats : heatsFor(eventId, span, maxCarsPerHeat, minCarsPerHeat)) {
                    List<Integer> sizes = heats.heats().stream().map(List::size).toList();
                    groups.add(new GroupPreview(heats.representative().getId(), heats.eventClassIds(), heats.rounds(),
                            heats.startType(), sizes, driversOf(heats)));
                    if (sizes.stream().anyMatch(size -> size < minCarsPerHeat)) {
                        checks.add(new Check(CheckKind.SMALL_HEAT, spanId, heats.eventClassIds()));
                    }
                }
                for (DayPlanView.Group group : span.groups()) {
                    List<Long> empty = group.eventClassIds().stream()
                            .filter(id -> entryRepository.findByEventClassIdAndStatus(id, EntryStatus.CONFIRMED).isEmpty())
                            .toList();
                    if (group.eventClassIds().isEmpty()) {
                        checks.add(new Check(CheckKind.EMPTY_GROUP, spanId, List.of()));
                    } else if (!empty.isEmpty()) {
                        checks.add(new Check(CheckKind.NO_ENTRIES, spanId, empty));
                    }
                }
                if (!groups.isEmpty()) {
                    spans.add(new SpanPreview(spanId, groups));
                }
            }
        }
        if (spans.stream().noneMatch(span -> span.groups().stream().anyMatch(g -> !g.heatSizes().isEmpty()))) {
            // generate refuses this with a 409, so the review says so instead of offering a button that fails
            checks.add(new Check(CheckKind.NOTHING_TO_GENERATE, null, List.of()));
        }
        return new Preview(roundRepository.existsByEventId(eventId), spans, checks);
    }

    /** What generating would make: whether a run order exists already, each span's groups, and the checks. */
    public record Preview(boolean runOrderExists, List<SpanPreview> spans, List<Check> checks) {}

    /** A span of the plan that makes races: its groups (a finals span has one, listing the classes with finals). */
    public record SpanPreview(Long spanId, List<GroupPreview> groups) {}

    /**
     * One group's heats: the class its heats are recorded against, its classes, how many rounds it runs, how its heats
     * start, the number of cars in each heat and who is in each heat in car order (both empty for finals, whose grids
     * are seeded after qualifying).
     */
    public record GroupPreview(Long eventClassId, List<Long> eventClassIds, int rounds, StartType startType,
                               List<Integer> heatSizes, List<List<HeatDriver>> heats) {}

    /** A driver in a previewed heat: the entry id the line-up is sent back by, and the name to show. */
    public record HeatDriver(Long entryId, String name) {}

    private List<List<HeatDriver>> driversOf(GroupHeats group) {
        Map<Long, Entry> entries = new HashMap<>();
        entryRepository.findAllById(group.heats().stream().flatMap(List::stream).toList())
                .forEach(e -> entries.put(e.getId(), e));
        Map<Long, String> names = new HashMap<>();
        competitorRepository.findAllById(entries.values().stream().map(Entry::getCompetitorId)
                .filter(Objects::nonNull).distinct().toList())
                .forEach((Competitor c) -> names.put(c.getId(), c.getDisplayName()));
        return group.heats().stream().map(heat -> heat.stream()
                .map(id -> new HeatDriver(id, entries.containsKey(id)
                        ? names.getOrDefault(entries.get(id).getCompetitorId(), "Driver") : "Driver"))
                .toList()).toList();
    }

    /** Something to look at before generating: what and where, with the classes it is about. */
    public record Check(CheckKind kind, Long spanId, List<Long> eventClassIds) {}

    /** The kinds of {@link Check}. */
    public enum CheckKind {
        /** A group of a span has no class. */
        EMPTY_GROUP,
        /** Classes in a heat span with no confirmed driver, so they get no heats. */
        NO_ENTRIES,
        /** A heat with fewer cars than the fewest worth a heat of their own. */
        SMALL_HEAT,
        /** No heat span has a driver in it, so generating is refused. */
        NOTHING_TO_GENERATE
    }

    /**
     * Copies each group's rules onto its classes' formats. Race control, scoring, finals and seeding all read the
     * class's format, so this is how a group's heat length, scoring and finals style take effect. A class that sits
     * in two groups with different rules has no single format to take, so that is refused before anything is written.
     * A group with no rules leaves its classes' formats as they are. A class that takes a group's rules loses its
     * override patch and its template reference, since both described the old format. The caller records the audit
     * entry for generating the day.
     *
     * @throws StateConflictException (HTTP 409) when a class is in two groups whose rules differ
     */
    private void applyGroupRules(DayPlanView plan) {
        Map<Long, RaceFormatConfig> rulesByClass = new HashMap<>();
        Map<Long, String> groupOfClass = new HashMap<>();
        for (DayPlanView.Day day : plan.days()) {
            for (DayPlanView.Span span : day.spans()) {
                for (DayPlanView.Group group : span.groups()) {
                    RaceFormatConfig rules = group.group().getRules();
                    if (rules == null) {
                        continue;
                    }
                    for (Long classId : group.eventClassIds()) {
                        RaceFormatConfig earlier = rulesByClass.putIfAbsent(classId, rules);
                        if (earlier != null && !earlier.equals(rules)) {
                            throw new StateConflictException("A class is in two groups with different rules (\""
                                    + groupOfClass.get(classId) + "\" and \"" + group.group().getName()
                                    + "\"). A class runs to one set of rules, so give both groups the same rules");
                        }
                        groupOfClass.putIfAbsent(classId, group.group().getName());
                    }
                }
            }
        }
        for (Map.Entry<Long, RaceFormatConfig> e : rulesByClass.entrySet()) {
            eventClassRepository.findById(e.getKey()).ifPresent(ec -> {
                boolean hasOverride = ec.getConfigOverride() != null && !ec.getConfigOverride().isEmpty();
                if (hasOverride || !e.getValue().equals(ec.getConfigSnapshot())) {
                    // The class no longer takes its format from a template, and an override patch (FORMAT-07)
                    // written against the old format would otherwise still beat the group's rules
                    ec.setConfigSnapshot(e.getValue());
                    ec.setConfigOverride(null);
                    ec.setTemplateId(null);
                    eventClassRepository.save(ec);
                }
            });
        }
    }

    /** One thing to write, in plan order: a practice or qualifying span's rounds, or a finals span's finals. */
    private sealed interface Step permits SpanHeats, FinalsSpan {}

    /** A span's id, type, ordering switch and the heats of each of its groups. */
    private record SpanHeats(Long spanId, RoundType type, boolean interlaced, List<GroupHeats> groups)
            implements Step {}

    /** A finals span: the classes with confirmed drivers, and the finals count the group's rules fix, if any. */
    private record FinalsSpan(Long spanId, List<Long> classIds, List<ClassFinalsConfig> overrides)
            implements Step {}

    /**
     * The classes of a finals span's groups that have confirmed drivers, in group order, with the number of finals
     * the class's Points Finals format asks for (or the group's, for a plan saved before classes carried the format).
     * Other formats leave the count to the class, as the old generator does.
     */
    private FinalsSpan finalsFor(DayPlanView.Span span) {
        List<Long> classIds = new ArrayList<>();
        List<ClassFinalsConfig> overrides = new ArrayList<>();
        for (DayPlanView.Group group : span.groups()) {
            for (Long classId : group.eventClassIds()) {
                if (classIds.contains(classId)
                        || entryRepository.findByEventClassIdAndStatus(classId, EntryStatus.CONFIRMED).isEmpty()) {
                    continue;
                }
                classIds.add(classId);
                // The finals count is the class's own format now that the planner edits it there; a group still
                // holding rules (a plan saved earlier) wins as it did before
                RaceFormatConfig format = group.group().getRules() != null ? group.group().getRules()
                        : eventClassRepository.findById(classId).map(raceFormatService::getEffectiveConfig).orElse(null);
                if (format instanceof PointsFinalsConfig points) {
                    overrides.add(new ClassFinalsConfig(classId, points.finalsCount()));
                }
            }
        }
        return new FinalsSpan(span.span().getId(), classIds, overrides);
    }

    private static RoundType roundType(SpanType type) {
        return switch (type) {
            case SEEDED_PRACTICE -> RoundType.PRACTICE;
            case QUALIFYING -> RoundType.QUALIFIER;
            default -> null;
        };
    }

    /** One group's heats (each a list of entry ids, in car order) and how many rounds it runs. */
    private record GroupHeats(EventClass representative, List<Long> eventClassIds, StartType startType, int rounds,
                              List<List<Long>> heats, List<List<List<Long>>> rotated) {

        /** The heats of round {@code roundInSpan} (1-based): the rotated plan's, else the same heats every round. */
        List<List<Long>> heatsOfRound(int roundInSpan) {
            return rotated == null ? heats : rotated.get(Math.min(roundInSpan, rotated.size()) - 1);
        }
    }

    private List<GroupHeats> heatsFor(Long eventId, DayPlanView.Span span, Integer maxCars, int minCars) {
        List<GroupHeats> out = new ArrayList<>();
        RoundType type = roundType(span.span().getSpanType());
        // A practice span's own start beats the group's rules; every other span starts as its rules say
        StartType ownStart = span.span().getSpanType().isPractice() ? span.span().getStartType() : null;
        for (DayPlanView.Group group : span.groups()) {
            if (group.eventClassIds().isEmpty()) {
                continue;
            }
            // In the group's stored order (event class id order), which is the order the classes' heats run in
            Map<Long, EventClass> found = new HashMap<>();
            eventClassRepository.findAllById(group.eventClassIds()).forEach(c -> found.put(c.getId(), c));
            List<EventClass> classes = group.eventClassIds().stream().map(found::get)
                    .filter(Objects::nonNull).toList();
            if (classes.isEmpty()) {
                continue;
            }
            if (group.group().isMixClasses()) {
                // The classes race in shared heats, recorded against the group's first class
                Long firstClassId = group.eventClassIds().get(0);
                EventClass representative = classes.stream().filter(c -> c.getId().equals(firstClassId)).findFirst()
                        .orElse(classes.get(0));
                addHeats(out, eventId, group, classes, representative, type, ownStart, maxCars, minCars, true);
            } else {
                // The default: the classes share the group's rules but each races its own heats
                for (EventClass ec : classes) {
                    addHeats(out, eventId, group, List.of(ec), ec, type, ownStart, maxCars, minCars, false);
                }
            }
        }
        return out;
    }

    /** Deals the drivers of {@code classes} into heats and adds them as one entry of {@code out}, if any drive. */
    private void addHeats(List<GroupHeats> out, Long eventId, DayPlanView.Group group, List<EventClass> classes,
                          EventClass representative, RoundType type, StartType ownStart, Integer maxCars, int minCars,
                          boolean mixed) {
        List<Entry> entries = new ArrayList<>();
        Map<Long, Map<Long, Integer>> standings = new HashMap<>();
        for (EventClass ec : classes) {
            standings.put(ec.getId(), championshipSeeding.positionsFor(eventId, ec.getRacingClassId()));
            entries.addAll(entryRepository.findByEventClassIdAndStatus(ec.getId(), EntryStatus.CONFIRMED));
        }
        if (entries.isEmpty()) {
            return;
        }
        if (mixed) {
            Set<Long> competitors = new HashSet<>();
            for (Entry e : entries) {
                if (e.getCompetitorId() != null && !competitors.add(e.getCompetitorId())) {
                    throw new StateConflictException("Group \"" + group.group().getName() + "\" has a driver entered "
                            + "in more than one of its classes, which can't race in mixed heats; untick \"Race these "
                            + "classes together\" or withdraw one entry");
                }
            }
        }
        entries.sort(Comparator
                .comparingInt((Entry e) -> e.getCompetitorId() == null ? Integer.MAX_VALUE
                        : standings.get(e.getEventClassId()).getOrDefault(e.getCompetitorId(), Integer.MAX_VALUE))
                .thenComparingLong(Entry::getId));
        // The caller's number when given; else the most the group's first class's format allows
        int carsInHeat = maxCars != null ? maxCars
                : representative.getConfigSnapshot() != null ? representative.getConfigSnapshot().maxCarsPerHeat()
                : RaceFormatConfig.DEFAULT_MAX_CARS_PER_HEAT;
        int heatCount = RoundGeneratorService.heatCount(entries.size(), carsInHeat, minCars);
        List<List<Long>> heats = new ArrayList<>();
        for (int h = 0; h < heatCount; h++) {
            heats.add(new ArrayList<>());
        }
        for (int i = 0; i < entries.size(); i++) {
            heats.get(RoundGeneratorService.snakeHeat(i, heatCount)).add(entries.get(i).getId());
        }
        int rounds = SpanRounds.of(type == RoundType.QUALIFIER ? SpanType.QUALIFYING : SpanType.SEEDED_PRACTICE,
                group.group().getRounds(),
                classes.stream().map(c -> formatOf(c, group.group().getRules())).toList());
        // A class that rotates its heats (Reedy, #953) has every qualifying round planned now, round 1 being the dealt heats
        RaceFormatConfig format = formatOf(representative, group.group().getRules());
        // The first class's format decides for a mixed group; Shikabane's random first draw has no place in a rotation
        boolean rotate = type == RoundType.QUALIFIER && format != null && format.rotateHeats() && rounds > 1
                && !(format instanceof ShikabaneConfig);
        out.add(new GroupHeats(representative, classes.stream().map(EventClass::getId).toList(),
                ownStart != null ? ownStart : startType(group.group().getRules(), representative, type), rounds, heats,
                rotate ? RotatingHeats.planFrom(heats, rounds) : null));
    }

    /**
     * The class's effective format, else the group's own rules (a plan saved before class formats were edited in the
     * planner), else null. A class override that does not fit is treated as no format here, deliberately: the bad
     * override surfaces where the format is read for its own sake, and the group's Rounds then applies.
     */
    private RaceFormatConfig formatOf(EventClass eventClass, RaceFormatConfig groupRules) {
        if (eventClass.getConfigSnapshot() == null) {
            return groupRules;
        }
        try {
            return raceFormatService.getEffectiveConfig(eventClass);
        } catch (IllegalStateException e) {
            return null;
        }
    }

    /** The group's own rules decide the start; a group with none uses its first class's old format. */
    private StartType startType(RaceFormatConfig rules, EventClass representative, RoundType type) {
        StartType fromRules = switch (rules) {
            case null -> null;
            case TimedRaceConfig timed -> timed.startType();
            case BumpUpConfig bumpUp -> bumpUp.qualifyingStartType();
            case PointsFinalsConfig points -> points.qualifyingStartType();
            case ShikabaneConfig shikabane -> shikabane.startType();
        };
        return fromRules != null ? fromRules : raceFormatService.startType(representative, type);
    }

    /** Writes one round of a span, its heats interlaced or in group order, and returns the races made. */
    private int persistRound(Long eventId, SpanHeats span, int roundNumber, int sequence, int roundInSpan) {
        Round round = new Round();
        round.setEventId(eventId);
        round.setType(span.type());
        round.setDaySpanId(span.spanId());
        round.setRoundNumber(roundNumber);
        round.setSequenceInEvent(sequence);
        round.setStatus(RoundStatus.PENDING);
        Round savedRound = roundRepository.save(round);

        List<GroupHeats> running = span.groups().stream().filter(g -> g.rounds() >= roundInSpan).toList();
        // Groups always run one after the other: interlacing is not offered, and a span saved with it set is ignored
        List<HeatOrdering.Slot> order = HeatOrdering.order(running.stream().map(g -> g.heats().size()).toList(), false);
        int seq = 1;
        for (HeatOrdering.Slot slot : order) {
            GroupHeats group = running.get(slot.group());
            Race race = new Race();
            race.setRoundId(savedRound.getId());
            race.setEventClassId(group.representative().getId());
            race.setHeatNumber(slot.heat());
            race.setSequenceInRound(seq++);
            race.setStartType(group.startType());
            race.setStatus(RaceStatus.PENDING);
            Race savedRace = raceRepository.save(race);
            List<Long> entryIds = group.heatsOfRound(roundInSpan).get(slot.heat() - 1);
            for (int pos = 0; pos < entryIds.size(); pos++) {
                RaceEntry entry = new RaceEntry();
                entry.setRaceId(savedRace.getId());
                entry.setEntryId(entryIds.get(pos));
                // A rotated round's grid is part of the plan; any other later round waits for the previous finish
                entry.setGridPosition(roundInSpan == 1 || group.rotated() != null ? pos + 1 : null);
                entry.setCarNumber(pos + 1);
                entry.setBumped(false);
                raceEntryRepository.save(entry);
            }
        }
        return order.size();
    }
}
