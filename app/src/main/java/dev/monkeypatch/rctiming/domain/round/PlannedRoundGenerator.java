package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanView;
import dev.monkeypatch.rctiming.domain.dayplan.HeatOrdering;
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
import dev.monkeypatch.rctiming.query.championship.ChampionshipSeedingQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Makes an event's practice and qualifying heats from its saved day plan instead of the old per-class formats
 * (#872). It is a separate path beside {@link RoundGeneratorService}, used only while the experimental day planner
 * switch is on, and leaves the old generator alone.
 *
 * <p>Each seeded practice or qualifying span becomes rounds. A class group's drivers (every confirmed entry in its
 * classes) are dealt into heats by the same championship-seeded snake draft the old generator uses, and its heats
 * repeat for the group's {@code rounds}. Inside a round the groups' heats run in the order the span's interlaced
 * switch gives ({@link HeatOrdering}). A heat is recorded against the first class of its group; each driver keeps
 * their own class through their entry. Finals, free practice, one-off races and breaks make no heats here: finals
 * placeholders follow in a later change.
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

    public PlannedRoundGenerator(DayPlanService dayPlans, RoundRepository roundRepository,
                                 RaceRepository raceRepository, RaceEntryRepository raceEntryRepository,
                                 EntryRepository entryRepository, EventClassRepository eventClassRepository,
                                 RaceFormatService raceFormatService, ChampionshipSeedingQuery championshipSeeding) {
        this.dayPlans = dayPlans;
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.entryRepository = entryRepository;
        this.eventClassRepository = eventClassRepository;
        this.raceFormatService = raceFormatService;
        this.championshipSeeding = championshipSeeding;
    }

    /**
     * Writes the rounds, races and race entries for every practice and qualifying span of the event's plan.
     *
     * @param maxCarsPerHeat fewest-heats limit: a group is split into enough heats to stay at or under this
     * @param minCarsPerHeat fewest cars worth a heat of their own, as in {@link RoundGeneratorService#heatCount}
     * @return the number of races made
     * @throws StateConflictException (HTTP 409) when the event already has a run order, has no plan, or no group
     *                                of a practice or qualifying span has a confirmed driver
     */
    public int generate(Long eventId, int maxCarsPerHeat, int minCarsPerHeat) {
        if (roundRepository.existsByEventId(eventId)) {
            throw new StateConflictException("Run order already generated for event " + eventId);
        }
        DayPlanView plan = dayPlans.get(eventId);
        if (plan.days().isEmpty()) {
            throw new StateConflictException("This event has no day plan yet");
        }
        Map<RoundType, Integer> roundNumbers = new EnumMap<>(RoundType.class);
        int sequence = 1;
        int races = 0;
        for (DayPlanView.Day day : plan.days()) {
            for (DayPlanView.Span span : day.spans()) {
                RoundType type = roundType(span.span().getSpanType());
                if (type == null) {
                    continue;
                }
                List<GroupHeats> groups = heatsFor(eventId, span, maxCarsPerHeat, minCarsPerHeat);
                int mostRounds = groups.stream().mapToInt(GroupHeats::rounds).max().orElse(0);
                for (int r = 1; r <= mostRounds; r++) {
                    int roundNumber = roundNumbers.merge(type, 1, Integer::sum);
                    sequence = persistRound(eventId, type, roundNumber, sequence, r == 1 && roundNumber == 1,
                            span.span().isInterlaced(), groups, r);
                    final int roundInSpan = r;
                    races += groups.stream().filter(g -> g.rounds() >= roundInSpan)
                            .mapToInt(g -> g.heats().size()).sum();
                }
            }
        }
        if (races == 0) {
            throw new StateConflictException("No drivers are entered in any class of a practice or qualifying "
                    + "span, so there is nothing to generate heats for");
        }
        return races;
    }

    private static RoundType roundType(SpanType type) {
        return switch (type) {
            case SEEDED_PRACTICE -> RoundType.PRACTICE;
            case QUALIFYING -> RoundType.QUALIFIER;
            default -> null;
        };
    }

    /** One group's heats (each a list of entry ids, in car order) and how many rounds it runs. */
    private record GroupHeats(EventClass representative, StartType startType, int rounds, List<List<Long>> heats) {}

    private List<GroupHeats> heatsFor(Long eventId, DayPlanView.Span span, int maxCars, int minCars) {
        List<GroupHeats> out = new ArrayList<>();
        for (DayPlanView.Group group : span.groups()) {
            if (group.eventClassIds().isEmpty()) {
                continue;
            }
            List<EventClass> classes = eventClassRepository.findAllById(group.eventClassIds());
            List<Entry> entries = new ArrayList<>();
            Map<Long, Map<Long, Integer>> standings = new java.util.HashMap<>();
            for (EventClass ec : classes) {
                standings.put(ec.getId(), championshipSeeding.positionsFor(eventId, ec.getRacingClassId()));
                entries.addAll(entryRepository.findByEventClassIdAndStatus(ec.getId(), EntryStatus.CONFIRMED));
            }
            if (entries.isEmpty()) {
                continue;
            }
            entries.sort(Comparator
                    .comparingInt((Entry e) -> e.getCompetitorId() == null ? Integer.MAX_VALUE
                            : standings.get(e.getEventClassId()).getOrDefault(e.getCompetitorId(), Integer.MAX_VALUE))
                    .thenComparingLong(Entry::getId));
            int heatCount = RoundGeneratorService.heatCount(entries.size(), maxCars, minCars);
            List<List<Long>> heats = new ArrayList<>();
            for (int h = 0; h < heatCount; h++) {
                heats.add(new ArrayList<>());
            }
            for (int i = 0; i < entries.size(); i++) {
                int pass = i / heatCount;
                int offset = i % heatCount;
                heats.get(pass % 2 == 0 ? offset : heatCount - 1 - offset).add(entries.get(i).getId());
            }
            EventClass representative = classes.get(0);
            RoundType type = roundType(span.span().getSpanType());
            out.add(new GroupHeats(representative, startType(group.group().getRules(), representative, type),
                    group.group().getRounds(), heats));
        }
        return out;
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

    /** Writes one round, its heats interlaced or in group order, and returns the next free event sequence. */
    private int persistRound(Long eventId, RoundType type, int roundNumber, int sequence, boolean firstOfKind,
                             boolean interlaced, List<GroupHeats> groups, int roundInSpan) {
        Round round = new Round();
        round.setEventId(eventId);
        round.setType(type);
        round.setRoundNumber(roundNumber);
        round.setSequenceInEvent(sequence);
        round.setStatus(RoundStatus.PENDING);
        Round savedRound = roundRepository.save(round);

        List<GroupHeats> running = groups.stream().filter(g -> g.rounds() >= roundInSpan).toList();
        List<HeatOrdering.Slot> order = HeatOrdering.order(running.stream().map(g -> g.heats().size()).toList(),
                interlaced);
        int seq = 1;
        for (HeatOrdering.Slot slot : order) {
            GroupHeats group = running.get(slot.group());
            Race race = new Race();
            race.setRoundId(savedRound.getId());
            race.setEventClassId(group.representative().getId());
            race.setHeatNumber(slot.heat());
            race.setSequenceInRound(seq++);
            race.setFinalLetter(null);
            race.setStartType(group.startType());
            race.setStatus(RaceStatus.PENDING);
            Race savedRace = raceRepository.save(race);
            List<Long> entryIds = group.heats().get(slot.heat() - 1);
            for (int pos = 0; pos < entryIds.size(); pos++) {
                RaceEntry entry = new RaceEntry();
                entry.setRaceId(savedRace.getId());
                entry.setEntryId(entryIds.get(pos));
                // Only the very first round of its kind is gridded; later rounds follow the previous finish
                entry.setGridPosition(firstOfKind ? pos + 1 : null);
                entry.setCarNumber(pos + 1);
                entry.setBumped(false);
                raceEntryRepository.save(entry);
            }
        }
        return sequence + 1;
    }
}
