package dev.monkeypatch.rctiming.query.championship;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.competitor.CategoryTags;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.domain.round.FinalLegScoring;
import dev.monkeypatch.rctiming.domain.round.FinalsPlacing;
import dev.monkeypatch.rctiming.domain.round.FinalsRoundsService;
import dev.monkeypatch.rctiming.query.racecontrol.FinalsRoundsDto;
import dev.monkeypatch.rctiming.domain.result.QualifyingStandingsService;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static dev.monkeypatch.rctiming.jooq.generated.tables.ChampionshipClasses.CHAMPIONSHIP_CLASSES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ChampionshipEventLinks.CHAMPIONSHIP_EVENT_LINKS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ChampionshipExclusions.CHAMPIONSHIP_EXCLUSIONS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ChampionshipPointsScale.CHAMPIONSHIP_POINTS_SCALE;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Championships.CHAMPIONSHIPS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.EventClasses.EVENT_CLASSES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Events.EVENTS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Races.RACES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ResultSnapshots.RESULT_SNAPSHOTS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Rounds.ROUNDS;

/**
 * Championship standings (CHAMP-01, CHAMP-02, CHAMP-04, CHAMP-07, CHAMP-08, CHAMP-09), worked out on demand
 * from the result snapshots of the linked events. Each event linked to the championship is a round.
 *
 * <p>A driver scores, per class, the points for their place in the event's overall result: the finals where the
 * class has them, otherwise its overall qualifying order (not each heat's own places). A driver on the grid at a round
 * who has no result in it has a DNS round worth nothing, which still counts towards Y. A round of finals is placed as
 * one: the A final's order, then the B final's without those who bumped up, and so on, so a B final win is not a first
 * place. The TQ and A-final winner bonuses are per driver, per class and per round: winning in two classes, or two
 * rounds, earns each. The TQ goes to one driver per class and round, the one at the top of the class's qualifying
 * table once all its qualifying heats are finished (the order finals are seeded in, so lowest points for a low-points
 * class), not to every heat winner. A round a driver is excluded from earns them nothing, bonuses included, and a TQ
 * they top is not passed down. Each driver's best X rounds count, and each class is ranked with countback.
 * Only classes added to the championship score, or every class while none is added.
 *
 * <p>Drivers are competitors (L5, #13): entries map to {@code entries.competitor_id}, so a driver with no login
 * still scores, and exclusions are keyed by competitor id. Reads only through the jOOQ DSL, with no repositories.
 */
@Service
@ReadTransaction
public class ChampionshipStandingsQuery {

    /**
     * The {@code racingClassId} of the overall table's rows, which rank every class together. No racing class has
     * this id (they start at 1), and it sorts ahead of the real classes.
     */
    public static final long OVERALL_CLASS_ID = 0L;

    private static final Logger log = LoggerFactory.getLogger(ChampionshipStandingsQuery.class);

    private final DSLContext dsl;
    private final ResultSnapshotJson snapshotJson;
    private final QualifyingStandingsService qualifyingStandings;
    private final RaceFormatService raceFormatService;
    private final EventClassRepository eventClassRepository;
    private final FinalsRoundsService finalsRounds;

    public ChampionshipStandingsQuery(DSLContext dsl, ResultSnapshotJson snapshotJson,
                                      QualifyingStandingsService qualifyingStandings,
                                      RaceFormatService raceFormatService,
                                      EventClassRepository eventClassRepository,
                                      FinalsRoundsService finalsRounds) {
        this.dsl = dsl;
        this.snapshotJson = snapshotJson;
        this.qualifyingStandings = qualifyingStandings;
        this.raceFormatService = raceFormatService;
        this.eventClassRepository = eventClassRepository;
        this.finalsRounds = finalsRounds;
    }

    /**
     * Whether an event class is run to the Shikabane format. Shikabane is for fun days, so its races never score
     * in a championship, whatever the championship's scoring source.
     */
    private boolean isShikabane(Long eventClassId) {
        return raceFormatService.shikabaneConfig(eventClassRepository.findById(eventClassId).orElse(null))
                .isPresent();
    }

    /**
     * The standings of every class in the championship, computed afresh from the stored results (nothing is saved).
     * Rows come grouped by racing class in class id order, and within a class by total points highest first, then
     * by display name; the position is the row's place in its class, so equal points are not given a shared rank
     * here. A driver appears once per class they scored or were on a grid in. Runs in one read snapshot, so the
     * rounds, rules and results agree with each other. After those tables come the championship's category splits,
     * if it has any (see {@link #withSplits}).
     *
     * @throws EntityNotFoundException if there is no such championship
     */
    public List<StandingsRowDto> computeStandings(Long championshipId) {
        return withSplits(championshipId, computeMainStandings(championshipId));
    }

    /**
     * The class and overall tables only, without the category splits (#494). For callers that read a driver's place
     * in a class or the overall table, such as seeding the next round and the results export, where a split's rows
     * would repeat a driver under the same class.
     *
     * @throws EntityNotFoundException if there is no such championship
     */
    public List<StandingsRowDto> computeMainStandings(Long championshipId) {
        Rules rules = rules(championshipId);
        List<ChampionshipRound> rounds = rounds(championshipId);
        Map<Long, EventResults> resultsByEvent = results(rounds);

        Tally tally = new Tally();
        for (ChampionshipRound round : rounds) {
            score(round, resultsByEvent.getOrDefault(round.eventId(), EventResults.NONE), rules, tally);
        }
        return StandingsRanking.rank(rows(tally, rules));
    }

    /**
     * Adds the category splits (Junior, Vet, F-Grade and so on) the championship asks for after its class and
     * overall tables (#494). A split repeats each table (every class, and the overall one) for the drivers who hold
     * the tag, with the points they earned, ranked again among themselves, so a Junior third overall but first Junior
     * is first in the split. Splits come in the championship's order, and a tag nobody holds gives no rows.
     */
    private List<StandingsRowDto> withSplits(Long championshipId, List<StandingsRowDto> main) {
        List<String> tags = CategoryTags.parse(dsl.select(CHAMPIONSHIPS.SPLIT_CATEGORIES).from(CHAMPIONSHIPS)
                .where(CHAMPIONSHIPS.ID.eq(championshipId)).fetchOne(CHAMPIONSHIPS.SPLIT_CATEGORIES));
        if (tags.isEmpty() || main.isEmpty()) {
            return main;
        }
        Set<Long> driverIds = main.stream().map(StandingsRowDto::driverId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, List<String>> held = new HashMap<>();
        dsl.select(COMPETITORS.ID, COMPETITORS.CATEGORIES).from(COMPETITORS)
                .where(COMPETITORS.ID.in(driverIds))
                .forEach(r -> held.put(r.get(COMPETITORS.ID), CategoryTags.parse(r.get(COMPETITORS.CATEGORIES))));

        List<StandingsRowDto> all = new ArrayList<>(main);
        for (String tag : tags) {
            List<StandingsRowDto> inSplit = main.stream()
                    .filter(r -> held.getOrDefault(r.driverId(), List.of()).stream().anyMatch(t -> CategoryTags.same(t, tag)))
                    .map(r -> new StandingsRowDto(r.driverId(), r.displayName(), r.racingClassId(), r.totalPoints(),
                            0, r.rounds(), tag))
                    .toList();
            all.addAll(StandingsRanking.rank(new ArrayList<>(inSplit)));
        }
        return all;
    }

    /**
     * What the place predictions need to score an event that has not finished: the championship's standing for one
     * class as it stood before the event.
     *
     * @param championshipId   the championship used: the lowest-numbered one that includes the event and scores
     *                         the class
     * @param championshipName its name
     * @param bestX            rounds that count for the class, or null for every round
     * @param pointsScale      points by event place
     * @param roundNumber      the event's round number in the championship
     * @param eventName        the event's name
     * @param before           the class's rows without the event's own round, ranked by their other rounds
     */
    public record ProjectionBasis(Long championshipId, String championshipName, Integer bestX,
                                  Map<Integer, Integer> pointsScale, int roundNumber, String eventName,
                                  List<StandingsRowDto> before) {}

    /**
     * The class's championship standing from before {@code eventId}, for projecting where drivers would end if the
     * event finished as predicted. The event's own round is taken out of each row (with the points it counted for),
     * and the other rounds are marked for best X, and the projection drops and ranks them again with the event's round added. Bonuses already earned are
     * kept, including a TQ bonus for this event once it is known. Empty when the event is in no championship that
     * scores the class.
     */
    public Optional<ProjectionBasis> projectionBasisFor(Long eventId, Long racingClassId) {
        List<Long> championshipIds = dsl.select(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID)
                .from(CHAMPIONSHIP_EVENT_LINKS)
                .where(CHAMPIONSHIP_EVENT_LINKS.EVENT_ID.eq(eventId))
                .orderBy(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID.asc())
                .fetch(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID);
        for (Long championshipId : championshipIds) {
            Rules rules = rules(championshipId);
            if (!rules.scores(racingClassId)) {
                continue;
            }
            ChampionshipRound round = rounds(championshipId).stream()
                    .filter(r -> r.eventId().equals(eventId)).findFirst().orElse(null);
            if (round == null) {
                continue;
            }
            List<StandingsRowDto> before = new ArrayList<>();
            for (StandingsRowDto row : computeMainStandings(championshipId)) {
                if (!Objects.equals(row.racingClassId(), racingClassId)) {
                    continue;
                }
                int counted = row.rounds().stream().filter(r -> !r.dropped() && !r.excluded())
                        .mapToInt(RoundResultDto::points).sum();
                int bonuses = row.totalPoints() - counted;
                List<RoundResultDto> others = row.rounds().stream()
                        .filter(r -> !eventId.equals(r.eventId()))
                        .map(r -> new RoundResultDto(r.roundNumber(), r.eventId(), r.eventName(), r.position(),
                                r.points(), r.excluded(), false))
                        .toList();
                // The best X rounds count, so the standing now matches the real table
                others = StandingsRanking.dropWorst(others, rules.bestXFromY(racingClassId).x());
                int total = bonuses + others.stream().filter(r -> !r.dropped() && !r.excluded())
                        .mapToInt(RoundResultDto::points).sum();
                before.add(new StandingsRowDto(row.driverId(), row.displayName(), row.racingClassId(), total, 0,
                        others, row.category()));
            }
            String name = dsl.select(CHAMPIONSHIPS.NAME).from(CHAMPIONSHIPS)
                    .where(CHAMPIONSHIPS.ID.eq(championshipId)).fetchOne(CHAMPIONSHIPS.NAME);
            return Optional.of(new ProjectionBasis(championshipId, name,
                    rules.bestXFromY(racingClassId).x(), rules.pointsScale(), round.roundNumber(),
                    round.eventName(), StandingsRanking.rank(before)));
        }
        return Optional.empty();
    }

    /**
     * What each finalist's place in the event's finals is worth in the championship the event belongs to, by race id
     * and then entry id, for showing on a final's result. The place is the one the standings use (across the whole
     * round of finals, see {@link #overallFinalPositions}), and the points are the championship's points scale at
     * that place, nil for a driver excluded from the event. Bonuses are not included. A final is left out until it
     * is placed, and so is a class the championship does not score. Where several championships include the event,
     * the lowest-numbered one that scores the class is used. A final run in legs is left out, since its places come
     * from the combined order, and so are the finals of a class run in rounds of finals (#865). Empty when the event is in no championship.
     */
    public Map<Long, Map<Long, Integer>> finalPointsFor(Long eventId) {
        List<Long> championshipIds = dsl.select(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID)
                .from(CHAMPIONSHIP_EVENT_LINKS)
                .where(CHAMPIONSHIP_EVENT_LINKS.EVENT_ID.eq(eventId))
                .orderBy(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID.asc())
                .fetch(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID);
        Map<Long, Map<Long, Integer>> pointsByRace = new HashMap<>();
        Set<Long> classesDone = new HashSet<>();
        for (Long championshipId : championshipIds) {
            Rules rules = rules(championshipId);
            ChampionshipRound round = rounds(championshipId).stream()
                    .filter(r -> r.eventId().equals(eventId)).findFirst().orElse(null);
            if (round == null) {
                continue;
            }
            EventResults results = results(List.of(round)).getOrDefault(eventId, EventResults.NONE);
            Map<Long, Map<Long, Integer>> places = overallFinalPositions(results.races(), results.firstOpenFinal());
            Set<RoundClass> inLegs = finalsInLegs(eventId);
            Set<Long> inRounds = roundsFinals(List.of(eventId)).stream().map(RoundsFinal::raceId)
                    .collect(Collectors.toSet());
            Set<Long> classesScored = new HashSet<>();
            for (FinishedRace race : results.races()) {
                if (!race.scores() || classesDone.contains(race.racingClassId())
                        || inRounds.contains(race.raceId())
                        || !rules.scores(race.racingClassId())
                        || inLegs.contains(new RoundClass(race.roundId(), race.racingClassId()))) {
                    continue;
                }
                classesScored.add(race.racingClassId());
                Map<Long, Integer> points = new HashMap<>();
                places.getOrDefault(race.raceId(), Map.of()).forEach((entryId, place) -> {
                    EntryRef entry = results.scoringEntries().get(entryId);
                    if (entry == null || entry.driverId() == null) {
                        return; // no driver, so the standings award nothing
                    }
                    points.put(entryId, rules.excluded(entry.driverId(), eventId) ? 0 : rules.points(place));
                });
                if (!points.isEmpty()) {
                    pointsByRace.put(race.raceId(), points);
                }
            }
            classesDone.addAll(classesScored);
        }
        return pointsByRace;
    }

    /**
     * What each driver's place in the overall qualifying order of a class with no finals is worth in the championship
     * the event belongs to, by racing class id and then entry id, for showing on the qualifying standings. The place
     * is the one the standings score from (see {@link #scoreFromQualifying}) and the points are the championship's
     * points scale at that place, nil for a driver excluded from the event. Bonuses are not included. A class is left
     * out until its qualifying is complete, and so is a class with finals (its points show on the finals) or one the
     * championship does not score. Where several championships include the event, the lowest-numbered one that
     * scores the class is used. Empty when the event is in no championship.
     */
    public Map<Long, Map<Long, Integer>> qualifyingPointsFor(Long eventId) {
        List<Long> championshipIds = dsl.select(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID)
                .from(CHAMPIONSHIP_EVENT_LINKS)
                .where(CHAMPIONSHIP_EVENT_LINKS.EVENT_ID.eq(eventId))
                .orderBy(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID.asc())
                .fetch(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID);
        Map<Long, Map<Long, Integer>> pointsByClass = new HashMap<>();
        for (Long championshipId : championshipIds) {
            Rules rules = rules(championshipId);
            ChampionshipRound round = rounds(championshipId).stream()
                    .filter(r -> r.eventId().equals(eventId)).findFirst().orElse(null);
            if (round == null) {
                continue;
            }
            EventResults results = results(List.of(round)).getOrDefault(eventId, EventResults.NONE);
            results.qualifyingOrder().forEach((racingClassId, order) -> {
                if (pointsByClass.containsKey(racingClassId) || !rules.scores(racingClassId)) {
                    return;
                }
                Map<Long, Integer> points = new HashMap<>();
                for (int i = 0; i < order.size(); i++) {
                    EntryRef entry = results.scoringEntries().get(order.get(i));
                    if (entry != null && entry.driverId() != null) {
                        points.put(order.get(i), rules.excluded(entry.driverId(), eventId) ? 0 : rules.points(i + 1));
                    }
                }
                if (!points.isEmpty()) {
                    pointsByClass.put(racingClassId, points);
                }
            });
        }
        return pointsByClass;
    }

    /** The rounds of finals at the event, by class, that run their A final in legs (a final with a heat above 1). */
    private Set<RoundClass> finalsInLegs(Long eventId) {
        return new HashSet<>(dsl.select(RACES.ROUND_ID, EVENT_CLASSES.RACING_CLASS_ID)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(RACES.EVENT_CLASS_ID))
                .where(ROUNDS.EVENT_ID.eq(eventId))
                .and(ROUNDS.TYPE.eq("FINAL"))
                .and(RACES.HEAT_NUMBER.gt(1))
                .fetch(r -> new RoundClass(r.get(RACES.ROUND_ID), r.get(EVENT_CLASSES.RACING_CLASS_ID))));
    }

    /** How the championship scores: everything but the results themselves. */
    private record Rules(boolean showOverall, BestXFromY bestXFromY, Map<Long, BestXFromY> classBestXFromY,
                         Map<Integer, Integer> pointsScale, int tqBonus, int aFinalBonus,
                         Set<DriverEvent> exclusions) {

        int points(int position) {
            return pointsScale.getOrDefault(position, 0);
        }

        boolean excluded(Long driverId, Long eventId) {
            return exclusions.contains(new DriverEvent(driverId, eventId));
        }

        /**
         * Whether the class scores in the championship: only the classes added to it do, and one with no classes
         * added yet scores every class that has results.
         */
        boolean scores(Long racingClassId) {
            return classBestXFromY.isEmpty() || classBestXFromY.containsKey(racingClassId);
        }

        /** The class's own best X from Y, either half falling back to the championship's. */
        BestXFromY bestXFromY(Long racingClassId) {
            BestXFromY own = classBestXFromY.get(racingClassId);
            if (own == null) {
                return bestXFromY;
            }
            return new BestXFromY(own.x() != null ? own.x() : bestXFromY.x(),
                    own.y() != null ? own.y() : bestXFromY.y());
        }
    }

    /** Best X rounds from Y; either is null when not set. */
    private record BestXFromY(Integer x, Integer y) {}

    /** A driver at one event, the key exclusions are kept by. */
    private record DriverEvent(Long driverId, Long eventId) {}

    /** Loads the championship's scoring settings, per-class overrides, points scale and exclusions. */
    private Rules rules(Long championshipId) {
        var championship = dsl
                .select(CHAMPIONSHIPS.BEST_X_FROM_Y_X, CHAMPIONSHIPS.BEST_X_FROM_Y_Y,
                        CHAMPIONSHIPS.TQ_BONUS_POINTS, CHAMPIONSHIPS.AFINAL_WINNER_BONUS_POINTS,
                        CHAMPIONSHIPS.SHOW_OVERALL_TABLE)
                .from(CHAMPIONSHIPS)
                .where(CHAMPIONSHIPS.ID.eq(championshipId))
                .fetchOne();
        if (championship == null) {
            throw new EntityNotFoundException("Championship not found: " + championshipId);
        }

        Map<Long, BestXFromY> classBestXFromY = new HashMap<>();
        dsl.select(CHAMPIONSHIP_CLASSES.RACING_CLASS_ID, CHAMPIONSHIP_CLASSES.BEST_X_FROM_Y_X,
                        CHAMPIONSHIP_CLASSES.BEST_X_FROM_Y_Y)
                .from(CHAMPIONSHIP_CLASSES)
                .where(CHAMPIONSHIP_CLASSES.CHAMPIONSHIP_ID.eq(championshipId))
                .forEach(r -> classBestXFromY.put(r.get(CHAMPIONSHIP_CLASSES.RACING_CLASS_ID),
                        new BestXFromY(r.get(CHAMPIONSHIP_CLASSES.BEST_X_FROM_Y_X),
                                r.get(CHAMPIONSHIP_CLASSES.BEST_X_FROM_Y_Y))));

        Map<Integer, Integer> pointsScale = new HashMap<>();
        dsl.select(CHAMPIONSHIP_POINTS_SCALE.POSITION, CHAMPIONSHIP_POINTS_SCALE.POINTS)
                .from(CHAMPIONSHIP_POINTS_SCALE)
                .where(CHAMPIONSHIP_POINTS_SCALE.CHAMPIONSHIP_ID.eq(championshipId))
                .forEach(r -> pointsScale.put(r.get(CHAMPIONSHIP_POINTS_SCALE.POSITION),
                        r.get(CHAMPIONSHIP_POINTS_SCALE.POINTS)));

        Set<DriverEvent> exclusions = new HashSet<>();
        dsl.select(CHAMPIONSHIP_EXCLUSIONS.DRIVER_ID, CHAMPIONSHIP_EXCLUSIONS.EVENT_ID)
                .from(CHAMPIONSHIP_EXCLUSIONS)
                .where(CHAMPIONSHIP_EXCLUSIONS.CHAMPIONSHIP_ID.eq(championshipId))
                .forEach(r -> exclusions.add(new DriverEvent(r.get(CHAMPIONSHIP_EXCLUSIONS.DRIVER_ID),
                        r.get(CHAMPIONSHIP_EXCLUSIONS.EVENT_ID))));

        return new Rules(championship.get(CHAMPIONSHIPS.SHOW_OVERALL_TABLE),
                new BestXFromY(championship.get(CHAMPIONSHIPS.BEST_X_FROM_Y_X),
                        championship.get(CHAMPIONSHIPS.BEST_X_FROM_Y_Y)),
                classBestXFromY, pointsScale,
                championship.get(CHAMPIONSHIPS.TQ_BONUS_POINTS),
                championship.get(CHAMPIONSHIPS.AFINAL_WINNER_BONUS_POINTS),
                exclusions);
    }

    /** An event linked to the championship. */
    private record ChampionshipRound(Long eventId, int roundNumber, String eventName) {}

    /** A finished race at a linked event, with its result rows best first. */
    private record FinishedRace(Long raceId, Long roundId, Long eventId, String roundType, String finalLetter,
                                Integer finalsRound, Long racingClassId, boolean scores, boolean abandoned,
                                List<ResultSnapshotDto.ResultRow> positions, Set<Long> grid) {}

    /** The finals of one class in one round, which the legs check looks a final up by. */
    private record RoundClass(Long roundId, Long racingClassId) {}

    /**
     * The finals of one class that are placed together: A, B, C and so on of one event and one round of finals
     * ({@code finalsRound} is null when the class has just one). Each final has a round of its own in the run order,
     * so the round id cannot be the key, or every final's winner would be placed 1st.
     */
    private record FinalsSet(Long eventId, Long racingClassId, Integer finalsRound) {}

    /** The competitor and racing class of an entry on the grid of a finished race. */
    private record EntryRef(Long driverId, Long racingClassId) {}

    /**
     * One event's finished races, and the entries on their grids by entry id: those of the races that score, and
     * those of every finished race, which the bonuses are paid from.
     */
    private record EventResults(List<FinishedRace> races, Map<Long, EntryRef> scoringEntries,
                                Map<Long, EntryRef> allEntries, Map<Long, String> displayNames,
                                Map<Long, Long> topQualifiers, Map<FinalsSet, String> firstOpenFinal,
                                Map<Long, List<Long>> qualifyingOrder) {

        static final EventResults NONE =
                new EventResults(List.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
    }

    /** The linked events in round number order. */
    private List<ChampionshipRound> rounds(Long championshipId) {
        return dsl.select(CHAMPIONSHIP_EVENT_LINKS.EVENT_ID, CHAMPIONSHIP_EVENT_LINKS.ROUND_NUMBER, EVENTS.NAME)
                .from(CHAMPIONSHIP_EVENT_LINKS)
                .join(EVENTS).on(EVENTS.ID.eq(CHAMPIONSHIP_EVENT_LINKS.EVENT_ID))
                .where(CHAMPIONSHIP_EVENT_LINKS.CHAMPIONSHIP_ID.eq(championshipId))
                .orderBy(CHAMPIONSHIP_EVENT_LINKS.ROUND_NUMBER.asc())
                .fetch(r -> new ChampionshipRound(r.get(CHAMPIONSHIP_EVENT_LINKS.EVENT_ID),
                        r.get(CHAMPIONSHIP_EVENT_LINKS.ROUND_NUMBER), r.get(EVENTS.NAME)));
    }

    /**
     * The finished races of every linked event and the entries on their grids, in two queries for the whole
     * championship. Each race's snapshot is read once, for both the points and the bonuses.
     */
    private Map<Long, EventResults> results(List<ChampionshipRound> rounds) {
        if (rounds.isEmpty()) {
            return Map.of();
        }
        List<Long> eventIds = rounds.stream().map(ChampionshipRound::eventId).toList();

        Map<Long, FinishedRace> races = new HashMap<>();
        Map<Long, EventResults> results = new HashMap<>();
        Map<Long, Boolean> shikabaneClasses = new HashMap<>();
        dsl.select(RACES.ID, RACES.ROUND_ID, RACES.EVENT_CLASS_ID, RACES.FINAL_LETTER, RACES.ABANDONED_AT, ROUNDS.TYPE, ROUNDS.EVENT_ID,
                        EVENT_CLASSES.RACING_CLASS_ID,
                        RESULT_SNAPSHOTS.POSITIONS_JSON)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(RACES.EVENT_CLASS_ID))
                .leftJoin(RESULT_SNAPSHOTS).on(RESULT_SNAPSHOTS.RACE_ID.eq(RACES.ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(RACES.STATUS.eq("FINISHED"))
                .forEach(r -> {
                    Long raceId = r.get(RACES.ID);
                    String roundType = r.get(ROUNDS.TYPE);
                    FinishedRace race = new FinishedRace(raceId, r.get(RACES.ROUND_ID), r.get(ROUNDS.EVENT_ID),
                            roundType, r.get(RACES.FINAL_LETTER), r.get(RACES.FINALS_ROUND),
                            r.get(EVENT_CLASSES.RACING_CLASS_ID),
                            // A Shikabane zombie round is a last chance for a place in A, not a final of its own
                            "FINAL".equals(roundType) && !"Z".equals(r.get(RACES.FINAL_LETTER))
                                    && !shikabaneClasses.computeIfAbsent(r.get(RACES.EVENT_CLASS_ID),
                                            this::isShikabane),
                            r.get(RACES.ABANDONED_AT) != null,
                            snapshotJson.positions(raceId, r.get(RESULT_SNAPSHOTS.POSITIONS_JSON)), new HashSet<>());
                    races.put(raceId, race);
                    results.computeIfAbsent(race.eventId(), k -> new EventResults(new ArrayList<>(),
                            new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                            new HashMap<>(), new HashMap<>())).races().add(race);
                });

        // The entry's own class, which can differ from the race's, decides which class a DNS is in
        dsl.select(RACE_ENTRIES.RACE_ID, RACE_ENTRIES.ENTRY_ID, ENTRIES.COMPETITOR_ID, EVENT_CLASSES.RACING_CLASS_ID,
                        COMPETITORS.DISPLAY_NAME)
                .from(RACE_ENTRIES)
                .join(RACES).on(RACES.ID.eq(RACE_ENTRIES.RACE_ID))
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(ENTRIES).on(ENTRIES.ID.eq(RACE_ENTRIES.ENTRY_ID))
                .leftJoin(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(ENTRIES.EVENT_CLASS_ID))
                .leftJoin(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(RACES.STATUS.eq("FINISHED"))
                .forEach(r -> {
                    FinishedRace race = races.get(r.get(RACE_ENTRIES.RACE_ID));
                    if (race == null) {
                        return; // a race with no event class, which the first query leaves out
                    }
                    EventResults event = results.get(race.eventId());
                    Long entryId = r.get(RACE_ENTRIES.ENTRY_ID);
                    EntryRef entry = new EntryRef(r.get(ENTRIES.COMPETITOR_ID), r.get(EVENT_CLASSES.RACING_CLASS_ID));
                    event.allEntries().put(entryId, entry);
                    race.grid().add(entryId);
                    if (race.scores()) {
                        event.scoringEntries().put(entryId, entry);
                    }
                    String displayName = r.get(COMPETITORS.DISPLAY_NAME);
                    if (entry.driverId() != null && displayName != null) {
                        event.displayNames().put(entry.driverId(), displayName);
                    }
                });
        combineFinalLegs(eventIds, results);
        combineFinalRounds(eventIds, results);
        loadQualifying(eventIds, results);
        loadOpenFinals(eventIds, results);
        return results;
    }

    /** The races that are the legs of one final: its round, class and letter. */
    private record LegGroup(Long roundId, Long eventClassId, String finalLetter) {}

    /** One leg of a final, whether or not it has finished. */
    private record Leg(Long raceId, int heatNumber, Long eventId) {}

    /**
     * Replaces the finished legs of a final run in legs (#427) with one race that carries the combined result, so
     * the final is placed, and its winner bonus paid, from the combined order. Until every leg has finished the legs
     * are left out altogether, so the final is not placed from the legs run so far; the finals below it wait for it
     * as for any final that is still to run. The combined race takes the first leg's id.
     */
    private void combineFinalLegs(List<Long> eventIds, Map<Long, EventResults> results) {
        Map<LegGroup, List<Leg>> groups = new LinkedHashMap<>();
        dsl.select(RACES.ID, RACES.ROUND_ID, RACES.EVENT_CLASS_ID, RACES.FINAL_LETTER, RACES.HEAT_NUMBER, ROUNDS.EVENT_ID)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(ROUNDS.TYPE.eq("FINAL"))
                .and(RACES.FINAL_LETTER.isNotNull())
                .orderBy(RACES.HEAT_NUMBER.asc())
                .forEach(r -> groups.computeIfAbsent(
                                new LegGroup(r.get(RACES.ROUND_ID), r.get(RACES.EVENT_CLASS_ID),
                                        r.get(RACES.FINAL_LETTER)), k -> new ArrayList<>())
                        .add(new Leg(r.get(RACES.ID), r.get(RACES.HEAT_NUMBER), r.get(ROUNDS.EVENT_ID))));
        groups.forEach((group, legs) -> {
            EventResults event = legs.size() < 2 ? null : results.get(legs.get(0).eventId());
            if (event == null) {
                return;
            }
            Set<Long> legIds = new HashSet<>();
            legs.forEach(leg -> legIds.add(leg.raceId()));
            Map<Long, Integer> heatOf = new HashMap<>();
            legs.forEach(leg -> heatOf.put(leg.raceId(), leg.heatNumber()));
            List<FinishedRace> finished = event.races().stream().filter(r -> legIds.contains(r.raceId()))
                    .sorted(Comparator.comparingInt((FinishedRace r) -> heatOf.get(r.raceId())))
                    .toList();
            event.races().removeAll(finished);
            if (finished.size() == legs.size()) {
                event.races().add(combinedLegs(finished, group.eventClassId()));
            }
        });
    }

    /** The combined result of an A final's finished legs as one race, best first (see {@link FinalLegScoring}). */
    private FinishedRace combinedLegs(List<FinishedRace> legs, Long eventClassId) {
        FinishedRace first = legs.get(0);
        Set<Long> drivers = new LinkedHashSet<>(first.grid());
        Map<Long, ResultSnapshotDto.ResultRow> sample = new HashMap<>();
        List<Map<Long, FinalLegScoring.Run>> runs = new ArrayList<>();
        for (FinishedRace leg : legs) {
            // An abandoned leg is over but has no result: it is left out of the scoring
            if (leg.abandoned()) {
                continue;
            }
            Map<Long, FinalLegScoring.Run> legRuns = new LinkedHashMap<>();
            for (ResultSnapshotDto.ResultRow row : leg.positions()) {
                legRuns.put(row.entryId(), new FinalLegScoring.Run(row.lapsCompleted(), row.totalTimeMs()));
                sample.putIfAbsent(row.entryId(), row);
                drivers.add(row.entryId());
            }
            runs.add(legRuns);
        }
        EventClass legClass = eventClassRepository.findById(eventClassId).orElse(null);
        int legsCounted = legClass == null ? 0 : raceFormatService.legsCounted(legClass);
        boolean zeroWinner = legClass != null && raceFormatService.winnerScoresZeroInLegs(legClass);
        List<ResultSnapshotDto.ResultRow> rows = new ArrayList<>();
        boolean lastLegBreaksTies = legClass != null && raceFormatService.lastLegBreaksTies(legClass);
        for (FinalLegScoring.Standing standing : FinalLegScoring.rank(runs, drivers, legsCounted, zeroWinner,
                lastLegBreaksTies)) {
            ResultSnapshotDto.ResultRow row = sample.get(standing.entryId());
            rows.add(new ResultSnapshotDto.ResultRow(rows.size() + 1, standing.entryId(),
                    row == null ? null : row.competitorId(), row == null ? "" : row.driverName(),
                    row == null ? "" : row.carNumber(), standing.laps(), standing.timeMs(), null, null));
        }
        return new FinishedRace(first.raceId(), first.roundId(), first.eventId(), first.roundType(),
                first.finalLetter(), first.finalsRound(), first.racingClassId(), first.scores(), false, rows,
                first.grid());
    }

    /** A final that is one of several rounds of finals. */
    private record RoundsFinal(Long raceId, Long eventClassId, Long eventId) {}

    /** The finals at the events that belong to a class run in rounds of finals (#865). */
    private List<RoundsFinal> roundsFinals(List<Long> eventIds) {
        return dsl.select(RACES.ID, RACES.EVENT_CLASS_ID, ROUNDS.EVENT_ID)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(RACES.FINALS_ROUND.isNotNull())
                .orderBy(RACES.ID)
                .fetch(r -> new RoundsFinal(r.get(RACES.ID), r.get(RACES.EVENT_CLASS_ID),
                        r.get(ROUNDS.EVENT_ID)));
    }

    /**
     * Replaces the finals of a class run in rounds (#865) with one race that carries the combined result, placed as
     * the A final, so the class scores its places and pays the winner bonus once per event. Until every round has
     * finished the finals are left out altogether, as the legs of an unfinished final are.
     */
    private void combineFinalRounds(List<Long> eventIds, Map<Long, EventResults> results) {
        Map<Long, List<RoundsFinal>> byClass = roundsFinals(eventIds).stream()
                .collect(Collectors.groupingBy(RoundsFinal::eventClassId, LinkedHashMap::new, Collectors.toList()));
        byClass.forEach((eventClassId, finals) -> {
            EventResults event = results.get(finals.get(0).eventId());
            if (event == null) {
                return;
            }
            Set<Long> raceIds = finals.stream().map(RoundsFinal::raceId).collect(Collectors.toSet());
            List<FinishedRace> finished = event.races().stream().filter(r -> raceIds.contains(r.raceId()))
                    .sorted(Comparator.comparing(FinishedRace::raceId))
                    .toList();
            event.races().removeAll(finished);
            FinalsRoundsDto combined = finalsRounds.forEventClass(eventClassId).orElse(null);
            if (finished.isEmpty() || combined == null || !combined.complete() || combined.rows().isEmpty()) {
                return;
            }
            Set<Long> grid = new LinkedHashSet<>();
            finished.forEach(r -> grid.addAll(r.grid()));
            List<ResultSnapshotDto.ResultRow> rows = combined.rows().stream()
                    .map(r -> new ResultSnapshotDto.ResultRow(r.position(), r.entryId(), r.competitorId(),
                            r.driverName(), r.carNumber(), r.laps(), r.timeMs(), null, null))
                    .toList();
            FinishedRace first = finished.get(0);
            event.races().add(new FinishedRace(first.raceId(), first.roundId(), first.eventId(), first.roundType(),
                    "A", first.finalsRound(), first.racingClassId(), first.scores(), false, rows, grid));
        });
    }

    /**
     * For each round of finals still to be finished, its first unfinished final by letter: the finals below it are
     * not placed until it is done, since a driver may yet bump up out of them.
     */
    private void loadOpenFinals(List<Long> eventIds, Map<Long, EventResults> results) {
        dsl.select(ROUNDS.EVENT_ID, RACES.FINALS_ROUND, EVENT_CLASSES.RACING_CLASS_ID, RACES.FINAL_LETTER)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(RACES.EVENT_CLASS_ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(ROUNDS.TYPE.eq("FINAL"))
                .and(RACES.STATUS.ne("FINISHED"))
                .forEach(r -> {
                    EventResults event = results.get(r.get(ROUNDS.EVENT_ID));
                    String letter = r.get(RACES.FINAL_LETTER);
                    if (event != null && letter != null) {
                        event.firstOpenFinal().merge(
                                new FinalsSet(r.get(ROUNDS.EVENT_ID), r.get(EVENT_CLASSES.RACING_CLASS_ID),
                                        r.get(RACES.FINALS_ROUND)), letter,
                                (a, b) -> a.compareTo(b) <= 0 ? a : b);
                    }
                });
    }

    /**
     * Reads each class's qualifying once it is complete (every heat finished, not all abandoned). The entry at the top
     * of the table the finals are seeded from is the TQ, which for a low-points class is the lowest score, not the
     * most laps; a class with a heat still to run has none yet. A class with no finals also gets its overall
     * qualifying order, which it scores from (see {@link #scoreFromQualifying}).
     */
    private void loadQualifying(List<Long> eventIds, Map<Long, EventResults> results) {
        Set<Long> classesWithFinals = new HashSet<>(dsl.selectDistinct(RACES.EVENT_CLASS_ID)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(ROUNDS.TYPE.eq("FINAL"))
                .fetch(RACES.EVENT_CLASS_ID));
        Map<Long, List<QualifyingHeat>> heatsByClass = new HashMap<>();
        dsl.select(RACES.EVENT_CLASS_ID, ROUNDS.EVENT_ID, EVENT_CLASSES.RACING_CLASS_ID, RACES.STATUS,
                        RACES.ABANDONED_AT)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(RACES.EVENT_CLASS_ID))
                .where(ROUNDS.EVENT_ID.in(eventIds))
                .and(ROUNDS.TYPE.eq("QUALIFIER"))
                .forEach(r -> heatsByClass.computeIfAbsent(r.get(RACES.EVENT_CLASS_ID), k -> new ArrayList<>())
                        .add(new QualifyingHeat(r.get(ROUNDS.EVENT_ID), r.get(EVENT_CLASSES.RACING_CLASS_ID),
                                "FINISHED".equals(r.get(RACES.STATUS)), r.get(RACES.ABANDONED_AT) != null)));
        heatsByClass.forEach((eventClassId, heats) -> {
            if (isShikabane(eventClassId)) {
                return; // no top qualifier bonus for a fun-day format
            }
            boolean complete = heats.stream().allMatch(QualifyingHeat::finished)
                    && heats.stream().anyMatch(h -> !h.abandoned());
            EventResults event = results.get(heats.get(0).eventId());
            if (!complete || event == null) {
                return;
            }
            Long racingClassId = heats.get(0).racingClassId();
            try {
                List<QualifyingStandingsService.QualifyingResult> ranked =
                        qualifyingStandings.rankedResultsFor(eventClassId);
                ranked.stream()
                        .findFirst()
                        .filter(top -> top.lapsCompleted() > 0)
                        .ifPresent(top -> event.topQualifiers().put(racingClassId, top.entryId()));
                if (!classesWithFinals.contains(eventClassId)) {
                    scoreFromQualifying(event, racingClassId, ranked);
                }
            } catch (RuntimeException e) {
                log.warn("No TQ for event class {}: its qualifying could not be ranked: {}", eventClassId,
                        e.getMessage());
            }
        });
    }

    /** A qualifying heat of an event class, for working out whether its qualifying is complete. */
    private record QualifyingHeat(Long eventId, Long racingClassId, boolean finished, boolean abandoned) {}

    /**
     * Scores a class that has no finals from its qualifying: the event's overall qualifying order, not each heat's
     * own places, so two heats of ten give twenty places. Called once all the class's heats are finished; every
     * driver who was on a qualifying grid is put on the scoring grid (a driver with no laps is a DNS), and those
     * with laps are placed in the order {@link QualifyingStandingsService} ranks them.
     */
    private static void scoreFromQualifying(EventResults event, Long racingClassId,
                                            List<QualifyingStandingsService.QualifyingResult> ranked) {
        for (FinishedRace race : event.races()) {
            if ("QUALIFIER".equals(race.roundType()) && Objects.equals(race.racingClassId(), racingClassId)) {
                for (Long entryId : race.grid()) {
                    EntryRef entry = event.allEntries().get(entryId);
                    if (entry != null) {
                        event.scoringEntries().put(entryId, entry);
                    }
                }
            }
        }
        List<Long> order = ranked.stream()
                .filter(r -> r.lapsCompleted() > 0)
                .map(QualifyingStandingsService.QualifyingResult::entryId)
                .toList();
        event.qualifyingOrder().put(racingClassId, order);
    }

    /** A driver in one racing class: one row of the standings. */
    private record DriverClass(Long driverId, Long racingClassId) {}

    /**
     * A driver's best qualifying and best final position in one class at one event; either is null when they had no
     * result of that kind.
     */
    private record SourcePositions(Integer qualifying, Integer finals) {

        static SourcePositions of(String roundType, int position) {
            return "QUALIFIER".equals(roundType)
                    ? new SourcePositions(position, null)
                    : new SourcePositions(null, position);
        }

        SourcePositions better(SourcePositions other) {
            return new SourcePositions(min(qualifying, other.qualifying), min(finals, other.finals));
        }

        /** The better of the positions the driver has. */
        int best() {
            return min(qualifying, finals);
        }

        /** The points of each position the driver has, summed (CHAMP-06). */
        int points(Rules rules) {
            return (qualifying != null ? rules.points(qualifying) : 0) + (finals != null ? rules.points(finals) : 0);
        }

        private static Integer min(Integer a, Integer b) {
            if (a == null) {
                return b;
            }
            return b == null ? a : Integer.valueOf(Math.min(a, b));
        }
    }

    /** A driver winning something in one class at one event (a round of the championship). */
    private record ClassRound(DriverClass driverClass, Long eventId) {}

    /** What the rounds add up to, before drops and ranking. */
    private static final class Tally {
        final Map<DriverClass, List<RoundResultDto>> rounds = new LinkedHashMap<>();
        final Map<Long, String> displayNames = new HashMap<>();
        final Set<ClassRound> tqWins = new HashSet<>();
        final Set<ClassRound> aFinalWins = new HashSet<>();

        void add(DriverClass driverClass, RoundResultDto round) {
            rounds.computeIfAbsent(driverClass, k -> new ArrayList<>()).add(round);
        }
    }

    /**
     * Adds one round's results to the tally: a result per driver and class who has a placed result, scored from their
     * place in the event's overall result (the finals, or the overall qualifying order for a class with none), and a
     * DNS result for each driver on a scoring grid who has none in their class. An excluded driver's round is kept,
     * flagged excluded and worth nothing.
     */
    private static void score(ChampionshipRound round, EventResults results, Rules rules, Tally tally) {
        Long eventId = round.eventId();
        tally.displayNames.putAll(results.displayNames());

        // Each driver's best place in each racing class: the finals of the round, or a class's overall qualifying
        Map<Long, Map<Long, Integer>> overallInFinals = overallFinalPositions(results.races(), results.firstOpenFinal());
        Map<Long, Map<Long, SourcePositions>> bestPositions = new HashMap<>();
        for (FinishedRace race : results.races()) {
            if (!race.scores()) {
                continue;
            }
            // A final is placed across the round (see overallFinalPositions)
            Map<Long, Integer> places = overallInFinals.getOrDefault(race.raceId(), Map.of());
            places.forEach((entryId, position) -> {
                EntryRef entry = results.scoringEntries().get(entryId);
                if (entry == null || entry.driverId() == null) {
                    return;
                }
                bestPositions.computeIfAbsent(race.racingClassId(), k -> new HashMap<>())
                        .merge(entry.driverId(), SourcePositions.of(race.roundType(), position),
                                SourcePositions::better);
            });
        }

        // A class with no finals scores from the event's overall qualifying order
        results.qualifyingOrder().forEach((racingClassId, order) -> {
            for (int i = 0; i < order.size(); i++) {
                EntryRef entry = results.scoringEntries().get(order.get(i));
                if (entry != null && entry.driverId() != null) {
                    bestPositions.computeIfAbsent(racingClassId, k -> new HashMap<>())
                            .merge(entry.driverId(), SourcePositions.of("QUALIFIER", i + 1), SourcePositions::better);
                }
            }
        });

        bonuses(eventId, results, rules, tally);

        bestPositions.forEach((racingClassId, positions) -> positions.forEach((driverId, position) -> {
            boolean excluded = rules.excluded(driverId, eventId);
            tally.add(new DriverClass(driverId, racingClassId), new RoundResultDto(round.roundNumber(), eventId,
                    round.eventName(), excluded ? 0 : position.best(), excluded ? 0 : position.points(rules),
                    excluded, false));
        }));

        // On a grid but in no result for their class: a DNS, which counts towards Y. A driver in several heats
        // is on several grids, and still has one DNS for the round.
        Set<DriverClass> didNotStart = new HashSet<>();
        for (EntryRef entry : results.scoringEntries().values()) {
            if (entry.driverId() == null || entry.racingClassId() == null) {
                continue;
            }
            boolean finished = bestPositions.getOrDefault(entry.racingClassId(), Map.of())
                    .containsKey(entry.driverId());
            DriverClass driverClass = new DriverClass(entry.driverId(), entry.racingClassId());
            if (!finished && didNotStart.add(driverClass)) {
                tally.add(driverClass, new RoundResultDto(round.roundNumber(), eventId, round.eventName(),
                        0, 0, rules.excluded(entry.driverId(), eventId), false));
            }
        }
    }

    /**
     * Each driver's place across a round of finals, by race and entry, as {@link FinalsPlacing} works it out. Rounds
     * and classes are kept apart.
     */
    private static Map<Long, Map<Long, Integer>> overallFinalPositions(List<FinishedRace> races,
                                                                       Map<FinalsSet, String> firstOpenFinal) {
        Map<FinalsSet, List<FinalsPlacing.Final>> finalsByRound = new LinkedHashMap<>();
        for (FinishedRace race : races) {
            if ("FINAL".equals(race.roundType())) {
                finalsByRound.computeIfAbsent(new FinalsSet(race.eventId(), race.racingClassId(), race.finalsRound()),
                        k -> new ArrayList<>()).add(new FinalsPlacing.Final(race.raceId(), race.finalLetter(),
                        race.positions(), race.grid()));
            }
        }
        Map<Long, Map<Long, Integer>> overall = new HashMap<>();
        finalsByRound.forEach((roundClass, finals) ->
                overall.putAll(FinalsPlacing.places(finals, firstOpenFinal.get(roundClass))));
        return overall;
    }

    /** Who topped qualifying (TQ) or won the A final at the round, from every finished race. */
    private static void bonuses(Long eventId, EventResults results, Rules rules, Tally tally) {
        topQualifiers(eventId, results, rules, tally);
        for (FinishedRace race : results.races()) {
            if (!"FINAL".equals(race.roundType()) || !"A".equals(race.finalLetter())) {
                continue;
            }
            for (ResultSnapshotDto.ResultRow row : race.positions()) {
                EntryRef entry = results.allEntries().get(row.entryId());
                if (entry == null || entry.driverId() == null || row.position() != 1
                        || rules.excluded(entry.driverId(), eventId)) {
                    continue;
                }
                tally.aFinalWins.add(new ClassRound(new DriverClass(entry.driverId(), race.racingClassId()), eventId));
            }
        }
    }

    /**
     * The TQ (CHAMP-07): in each class, the entry that topped qualifying once it was complete (see
     * {@link #loadQualifying}). A driver excluded from the round earns nothing, and the TQ is not passed to the
     * next car.
     */
    private static void topQualifiers(Long eventId, EventResults results, Rules rules, Tally tally) {
        results.topQualifiers().forEach((racingClassId, entryId) -> {
            EntryRef entry = results.allEntries().get(entryId);
            if (entry != null && entry.driverId() != null && !rules.excluded(entry.driverId(), eventId)) {
                tally.tqWins.add(new ClassRound(new DriverClass(entry.driverId(), racingClassId), eventId));
            }
        });
    }

    /** One unranked row per driver and class: rounds marked with their drops, and the total with the bonuses added. */
    private static List<StandingsRowDto> rows(Tally tally, Rules rules) {
        List<StandingsRowDto> rows = new ArrayList<>();
        tally.rounds.forEach((driverClass, rounds) -> {
            if (!rules.scores(driverClass.racingClassId())) {
                return;
            }
            List<RoundResultDto> marked = StandingsRanking.dropWorst(rounds,
                    rules.bestXFromY(driverClass.racingClassId()).x());
            int totalPoints = marked.stream()
                    .filter(r -> !r.dropped() && !r.excluded())
                    .mapToInt(RoundResultDto::points)
                    .sum();
            totalPoints += rules.tqBonus() * roundsWon(tally.tqWins, driverClass);
            totalPoints += rules.aFinalBonus() * roundsWon(tally.aFinalWins, driverClass);
            rows.add(new StandingsRowDto(driverClass.driverId(),
                    tally.displayNames.getOrDefault(driverClass.driverId(), ""),
                    driverClass.racingClassId(), totalPoints, 0, marked));
        });
        if (rules.showOverall()) {
            rows.addAll(overallRows(tally, rules));
        }
        return rows;
    }

    /**
     * The overall table: one row per driver across every class that scores, ranked together. A driver's round is
     * their best result in any class at that event, the best X rounds of the championship's own rule count (a
     * class's own override does not apply), and the TQ and A-final bonuses they won in any class are added.
     */
    private static List<StandingsRowDto> overallRows(Tally tally, Rules rules) {
        Map<Long, Map<Integer, RoundResultDto>> roundsByDriver = new LinkedHashMap<>();
        tally.rounds.forEach((driverClass, rounds) -> {
            if (!rules.scores(driverClass.racingClassId())) {
                return;
            }
            for (RoundResultDto round : rounds) {
                roundsByDriver.computeIfAbsent(driverClass.driverId(), k -> new TreeMap<>())
                        .merge(round.roundNumber(), round, ChampionshipStandingsQuery::betterRound);
            }
        });
        List<StandingsRowDto> rows = new ArrayList<>();
        roundsByDriver.forEach((driverId, byRound) -> {
            List<RoundResultDto> marked = StandingsRanking.dropWorst(new ArrayList<>(byRound.values()),
                    rules.bestXFromY(null).x());
            int totalPoints = marked.stream()
                    .filter(r -> !r.dropped() && !r.excluded())
                    .mapToInt(RoundResultDto::points)
                    .sum();
            totalPoints += rules.tqBonus() * bonusesWon(tally.tqWins, driverId, rules);
            totalPoints += rules.aFinalBonus() * bonusesWon(tally.aFinalWins, driverId, rules);
            rows.add(new StandingsRowDto(driverId, tally.displayNames.getOrDefault(driverId, ""),
                    OVERALL_CLASS_ID, totalPoints, 0, marked));
        });
        return rows;
    }

    /** The better of a driver's results in one round: more points, then the better real place over a DNS. */
    private static RoundResultDto betterRound(RoundResultDto a, RoundResultDto b) {
        if (a.points() != b.points()) {
            return b.points() > a.points() ? b : a;
        }
        if (a.position() == 0 || (b.position() != 0 && b.position() < a.position())) {
            return b;
        }
        return a;
    }

    /** How many class rounds the driver won a bonus in, across the classes that score. */
    private static int bonusesWon(Set<ClassRound> wins, Long driverId, Rules rules) {
        return (int) wins.stream()
                .filter(w -> w.driverClass().driverId().equals(driverId)
                        && rules.scores(w.driverClass().racingClassId()))
                .count();
    }

    /** How many rounds the driver won in the class: each is paid its bonus once. */
    private static int roundsWon(Set<ClassRound> wins, DriverClass driverClass) {
        return (int) wins.stream().filter(w -> w.driverClass().equals(driverClass)).count();
    }
}
