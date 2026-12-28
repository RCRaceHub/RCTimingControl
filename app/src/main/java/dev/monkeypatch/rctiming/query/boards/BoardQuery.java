package dev.monkeypatch.rctiming.query.boards;

import dev.monkeypatch.rctiming.domain.round.BumpUpSeedingService;
import dev.monkeypatch.rctiming.domain.event.PracticeRanking;
import dev.monkeypatch.rctiming.domain.race.RaceLabel;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.RunOrderSort;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SelectLimitStep;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.EventClasses.EVENT_CLASSES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Events.EVENTS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RacingClasses.RACING_CLASSES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Races.RACES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Rounds.ROUNDS;
import static dev.monkeypatch.rctiming.domain.round.BumpUpSeedingService.ZOMBIE_LETTER;

/**
 * jOOQ read side of the spectator boards (L12).
 * Everything is scoped to one event, which is the one asked for or, by default, the event
 * that is racing now. Called anonymously from the board endpoints, so it returns display data only. Each method is its
 * own read snapshot, so a board that calls several can see a race move between them. "Run order" below is the
 * round's sequence in the event, then the race's sequence in the round, then
 * heat number, then id.
 */
@Component
@ReadTransaction
public class BoardQuery {

    /** The event a board is showing. */
    public record BoardEvent(long id, String name) {}

    private final DSLContext dsl;

    public BoardQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /**
     * The event to show: {@code requested} if it exists (empty if it doesn't). With no request,
     * the event with a running or stopped race, else the most recent {@code IN_PROGRESS} event,
     * so a board keeps its event between races. Empty only when neither exists.
     */
    public Optional<BoardEvent> resolveEvent(Long requested) {
        if (requested != null) {
            return dsl.select(EVENTS.ID, EVENTS.NAME).from(EVENTS).where(EVENTS.ID.eq(requested))
                    .fetchOptional(r -> new BoardEvent(r.get(EVENTS.ID), r.get(EVENTS.NAME)));
        }
        Optional<BoardEvent> racing = dsl.select(EVENTS.ID, EVENTS.NAME)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(EVENTS).on(EVENTS.ID.eq(ROUNDS.EVENT_ID))
                .where(RACES.STATUS.in("RUNNING", "STOPPED"))
                .orderBy(RACES.STARTED_AT.desc().nullsLast(), RACES.ID.desc())
                .limit(1)
                .fetchOptional(r -> new BoardEvent(r.get(EVENTS.ID), r.get(EVENTS.NAME)));
        if (racing.isPresent()) {
            return racing;
        }
        return dsl.select(EVENTS.ID, EVENTS.NAME)
                .from(EVENTS)
                .where(EVENTS.STATUS.eq("IN_PROGRESS"))
                .orderBy(EVENTS.EVENT_DATE.desc(), EVENTS.ID.desc())
                .limit(1)
                .fetchOptional(r -> new BoardEvent(r.get(EVENTS.ID), r.get(EVENTS.NAME)));
    }

    /** Where the racing day is, for the screens that show sponsors when racing is quiet. */
    public enum DayProgress {
        /** The event has no races. */
        NONE,
        /** No heat has been called yet. */
        BEFORE,
        /** A heat is on the grid, running or stopped. */
        ACTIVE,
        /** Some heats are done and others are waiting, with none under way. */
        BETWEEN,
        /** Every heat has finished. */
        AFTER
    }

    /** How far through its heats the event is, counted over all its races, from the read pool. */
    public DayProgress dayProgress(long eventId) {
        Map<String, Integer> counts = new HashMap<>();
        dsl.select(RACES.STATUS, DSL.count())
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(ROUNDS.EVENT_ID.eq(eventId))
                .groupBy(RACES.STATUS)
                .forEach(r -> counts.put(r.get(RACES.STATUS), r.value2()));
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        int pending = counts.getOrDefault("PENDING", 0);
        int finished = counts.getOrDefault("FINISHED", 0);
        if (total == 0) {
            return DayProgress.NONE;
        }
        if (total > pending + finished) {
            return DayProgress.ACTIVE;
        }
        return pending == total ? DayProgress.BEFORE : finished == total ? DayProgress.AFTER : DayProgress.BETWEEN;
    }

    /** How the event ranks practice, read on the read pool because the board polls it anonymously. */
    public PracticeRanking practiceRanking(long eventId) {
        return dsl.select(EVENTS.PRACTICE_RANKING).from(EVENTS).where(EVENTS.ID.eq(eventId))
                .fetchOptional(r -> PracticeRanking.valueOf(r.get(EVENTS.PRACTICE_RANKING)))
                .orElse(PracticeRanking.FASTEST);
    }

    /** The race on track: a running race, or failing that a stopped one. */
    public Optional<BoardRaceDto> currentRace(long eventId) {
        return first(eventId, RACES.STATUS.eq("RUNNING"), runOrder())
                .or(() -> first(eventId, RACES.STATUS.eq("STOPPED"), runOrder()));
    }

    /**
     * The race up next: one already called to the grid, else the first pending race in run
     * order. Grid first, because a race director who skips ahead (CTRL-09) calls the grid on
     * the race they skipped to while earlier races stay pending.
     */
    public Optional<BoardRaceDto> nextRace(long eventId) {
        return first(eventId, RACES.STATUS.eq("GRID"), runOrder())
                .or(() -> first(eventId, RACES.STATUS.eq("PENDING"), runOrder()));
    }

    /** The race that finished most recently. */
    public Optional<BoardRaceDto> lastCompletedRace(long eventId) {
        return first(eventId, RACES.STATUS.eq("FINISHED"),
                List.of(RACES.FINISHED_AT.desc().nullsLast(), RACES.ID.desc()));
    }

    /**
     * The qualifying heat that finished most recently, whatever has been raced since, so the qualifying table can
     * stay up once the finals have started. It is the latest across all classes, not the class now on track.
     */
    public Optional<BoardRaceDto> lastCompletedQualifier(long eventId) {
        return lastCompletedOfType(eventId, "QUALIFIER");
    }

    /** The practice heat that finished most recently, for the practice table before qualifying has started. */
    public Optional<BoardRaceDto> lastCompletedPractice(long eventId) {
        return lastCompletedOfType(eventId, "PRACTICE");
    }

    private Optional<BoardRaceDto> lastCompletedOfType(long eventId, String roundType) {
        return first(eventId, RACES.STATUS.eq("FINISHED").and(ROUNDS.TYPE.eq(roundType)),
                List.of(RACES.FINISHED_AT.desc().nullsLast(), RACES.ID.desc()));
    }

    /** The other finished heats in this race's round and class, whose laps count towards the round's fastest. */
    public List<Long> finishedRaceIdsInRound(long raceId) {
        var race = RACES.as("this_race");
        return dsl.select(RACES.ID)
                .from(RACES)
                .join(race).on(race.ROUND_ID.eq(RACES.ROUND_ID).and(race.EVENT_CLASS_ID.eq(RACES.EVENT_CLASS_ID)))
                .where(race.ID.eq(raceId))
                .and(RACES.ID.ne(raceId))
                .and(RACES.STATUS.eq("FINISHED"))
                .orderBy(RACES.ID)
                .fetch(RACES.ID);
    }

    /** A competitor's earlier heat: the race and the entry the competitor raced it under. */
    public record PreviousHeat(long raceId, long entryId) {}

    /**
     * Each competitor's most recent earlier finished heat of the same round type (practice, qualifier or final) in the
     * same event, for comparing a run with the driver's last one. "Earlier" is by run order: the round's sequence in
     * the event, then the race's sequence in the round. Abandoned heats are skipped, and so is any competitor with no
     * such heat, who is left out of the map.
     *
     * @param raceId        the heat to compare against; an unknown race gives an empty map
     * @param competitorIds the competitors to look up
     */
    public Map<Long, PreviousHeat> previousHeats(long raceId, Collection<Long> competitorIds) {
        if (competitorIds.isEmpty()) {
            return Map.of();
        }
        var thisRace = RACES.as("this_race");
        var thisRound = ROUNDS.as("this_round");
        Record key = dsl.select(thisRound.EVENT_ID, thisRound.TYPE, thisRound.SEQUENCE_IN_EVENT, thisRace.SEQUENCE_IN_ROUND,
                        thisRace.EVENT_CLASS_ID)
                .from(thisRace)
                .join(thisRound).on(thisRound.ID.eq(thisRace.ROUND_ID))
                .where(thisRace.ID.eq(raceId))
                .fetchOne();
        if (key == null) {
            return Map.of();
        }
        int roundSequence = key.get(thisRound.SEQUENCE_IN_EVENT);
        int raceSequence = key.get(thisRace.SEQUENCE_IN_ROUND);
        Map<Long, PreviousHeat> previous = new HashMap<>();
        // Oldest first, so a later heat replaces an earlier one
        dsl.select(RACES.ID, ROUNDS.SEQUENCE_IN_EVENT, RACES.SEQUENCE_IN_ROUND, RACE_ENTRIES.ENTRY_ID, ENTRIES.COMPETITOR_ID)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(RACE_ENTRIES).on(RACE_ENTRIES.RACE_ID.eq(RACES.ID))
                .join(ENTRIES).on(ENTRIES.ID.eq(RACE_ENTRIES.ENTRY_ID))
                .where(ROUNDS.EVENT_ID.eq(key.get(thisRound.EVENT_ID)))
                .and(ROUNDS.TYPE.eq(key.get(thisRound.TYPE)))
                .and(RACES.EVENT_CLASS_ID.eq(key.get(thisRace.EVENT_CLASS_ID)))
                .and(RACES.STATUS.eq("FINISHED"))
                .and(RACES.ABANDONED_AT.isNull())
                .and(RACES.ID.ne(raceId))
                .and(ENTRIES.COMPETITOR_ID.in(competitorIds))
                .orderBy(ROUNDS.SEQUENCE_IN_EVENT, RACES.SEQUENCE_IN_ROUND, RACES.ID)
                .forEach(r -> {
                    int round = r.get(ROUNDS.SEQUENCE_IN_EVENT);
                    int race = r.get(RACES.SEQUENCE_IN_ROUND);
                    if (round < roundSequence || (round == roundSequence && race < raceSequence)) {
                        previous.put(r.get(ENTRIES.COMPETITOR_ID),
                                new PreviousHeat(r.get(RACES.ID), r.get(RACE_ENTRIES.ENTRY_ID)));
                    }
                });
        return previous;
    }

    /** The 1-based grid place of each entry in a race; an entry with no grid place is left out. */
    public Map<Long, Integer> gridPositions(long raceId) {
        Map<Long, Integer> grid = new HashMap<>();
        dsl.select(RACE_ENTRIES.ENTRY_ID, RACE_ENTRIES.GRID_POSITION)
                .from(RACE_ENTRIES)
                .where(RACE_ENTRIES.RACE_ID.eq(raceId), RACE_ENTRIES.GRID_POSITION.isNotNull())
                .forEach(r -> grid.put(r.get(RACE_ENTRIES.ENTRY_ID), r.get(RACE_ENTRIES.GRID_POSITION)));
        return grid;
    }

    /** The competitor behind each entry, so a board can apply that competitor's public name setting. */
    public Map<Long, Long> competitorIds(Collection<Long> entryIds) {
        if (entryIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> ids = new HashMap<>();
        dsl.select(ENTRIES.ID, ENTRIES.COMPETITOR_ID).from(ENTRIES).where(ENTRIES.ID.in(entryIds))
                .forEach(r -> ids.put(r.get(ENTRIES.ID), r.get(ENTRIES.COMPETITOR_ID)));
        return ids;
    }

    /** The car number each entry raced under, for names that stand in a number when the competitor is hidden. */
    public Map<Long, String> carNumbers(Collection<Long> entryIds) {
        if (entryIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> numbers = new HashMap<>();
        dsl.select(RACE_ENTRIES.ENTRY_ID, RACE_ENTRIES.CAR_NUMBER).from(RACE_ENTRIES)
                .where(RACE_ENTRIES.ENTRY_ID.in(entryIds)).and(RACE_ENTRIES.CAR_NUMBER.isNotNull())
                .orderBy(RACE_ENTRIES.ID)
                .forEach(r -> numbers.put(r.get(RACE_ENTRIES.ENTRY_ID), String.valueOf(r.get(RACE_ENTRIES.CAR_NUMBER))));
        return numbers;
    }

    private static List<SortField<?>> runOrder() {
        return RunOrderSort.ascending();
    }

    private Optional<BoardRaceDto> first(long eventId, Condition status, List<SortField<?>> order) {
        return raceSelect(ROUNDS.EVENT_ID.eq(eventId).and(status), order)
                .limit(1)
                .fetchOptional(this::toDto);
    }

    /** Every race of the event in run order (round, then race in round, then heat), whatever its status. */
    public List<BoardRaceDto> racesOfEvent(long eventId) {
        return raceSelect(ROUNDS.EVENT_ID.eq(eventId), runOrder()).fetch(this::toDto);
    }

    /** One race, empty when there is none with the id. */
    public Optional<BoardRaceDto> race(long raceId) {
        return raceSelect(RACES.ID.eq(raceId), runOrder()).limit(1).fetchOptional(this::toDto);
    }

    /** The select every race lookup here shares: a race with its round, class and colour. */
    private SelectLimitStep<? extends Record> raceSelect(Condition where, List<SortField<?>> order) {
        return dsl
                .select(
                        RACES.ID,
                        ROUNDS.TYPE,
                        ROUNDS.ROUND_NUMBER,
                        RACING_CLASSES.NAME.as("className"),
                        RACES.HEAT_NUMBER,
                        RACES.FINAL_LETTER,
                        RACES.FINALS_ROUND,
                        RACES.STATUS,
                        RACING_CLASSES.COLOUR,
                        RACES.EVENT_CLASS_ID)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .join(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(RACES.EVENT_CLASS_ID))
                .join(RACING_CLASSES).on(RACING_CLASSES.ID.eq(EVENT_CLASSES.RACING_CLASS_ID))
                .where(where)
                .orderBy(order);
    }

    /**
     * The places that move up from a final: the bump slots of the final above it in the same class (B moves into A,
     * and the zombie round's winner into A). Zero for an A final, a heat, or when the final above does not exist.
     * Runs on the board's read snapshot, from the thread serving the anonymous board request.
     *
     * <p>A final in legs has several races with the letter and only the first holds the slots, so the largest
     * count is taken. The A final's slots include one for the zombie round's winner (see
     * {@code BumpUpSeedingService}), which does not come from the final below until the zombie round has ended, so
     * that place is left out of the count while a zombie race is still to finish.
     */
    private int bumpUpPlaces(long eventClassId, String finalLetter) {
        if (finalLetter == null || finalLetter.length() != 1) {
            return 0;
        }
        if (ZOMBIE_LETTER.equals(finalLetter)) {
            return 1;
        }
        char above = (char) (finalLetter.charAt(0) - 1);
        if (above < 'A') {
            return 0;
        }
        int slots = dsl.select(DSL.max(RACES.BUMP_SLOTS)).from(RACES)
                .where(RACES.EVENT_CLASS_ID.eq(eventClassId), RACES.FINAL_LETTER.eq(String.valueOf(above)))
                .fetchOptional(0, Integer.class)
                .orElse(0);
        if (above == 'A' && slots > 0 && dsl.fetchExists(RACES,
                RACES.EVENT_CLASS_ID.eq(eventClassId), RACES.FINAL_LETTER.eq(ZOMBIE_LETTER),
                RACES.STATUS.ne("FINISHED"))) {
            slots--;
        }
        return slots;
    }

    private BoardRaceDto toDto(Record r) {
        String roundType = r.get(ROUNDS.TYPE);
        int roundNumber = r.get(ROUNDS.ROUND_NUMBER);
        String className = r.get("className", String.class);
        int heatNumber = r.get(RACES.HEAT_NUMBER);
        String finalLetter = r.get(RACES.FINAL_LETTER);
        return new BoardRaceDto(
                r.get(RACES.ID),
                RaceLabel.of(roundType, roundNumber, className, heatNumber, finalLetter,
                        r.get(RACES.FINALS_ROUND)),
                roundType,
                roundNumber,
                className,
                heatNumber,
                finalLetter,
                r.get(RACES.STATUS),
                r.get(RACING_CLASSES.COLOUR),
                bumpUpPlaces(r.get(RACES.EVENT_CLASS_ID), finalLetter),
                r.get(RACES.FINALS_ROUND));
    }
}
