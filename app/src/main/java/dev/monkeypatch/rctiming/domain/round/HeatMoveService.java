package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Changes who is in the heats that have not been called yet: moves a driver from one heat to another, such as when a
 * withdrawal leaves the heats lopsided, changes a driver's place on a heat's grid (car numbers always equal grid
 * places), and adds a late entry (a walk-in made after the run order was generated) to
 * a heat. Each change runs in one transaction with its audit row, on a request thread.
 *
 * <p>An official can lock a driver's place, or a whole heat (#1119): a lock refuses a move or grid change that would
 * take the driver, add to or take from the heat, or shift a locked driver's grid place. {@link #apply} runs a list of
 * such changes as one transaction, which is how the heat organiser applies a staged draft: if any step is refused,
 * none of them is kept.
 *
 * <p>Seeding from practice and regenerating the run order honour the locks too ({@link PracticeSeedingService},
 * {@link HeatLockCarryOver}). The endpoints work with the {@code heatBoard} experiment off, since only the board
 * screen is experimental.
 */
@Service
@Transactional
public class HeatMoveService {

    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final RoundRepository roundRepository;
    private final EntryRepository entryRepository;
    private final AuditService audit;

    public HeatMoveService(RaceRepository raceRepository,
                           RaceEntryRepository raceEntryRepository,
                           RoundRepository roundRepository,
                           EntryRepository entryRepository,
                           AuditService audit) {
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.roundRepository = roundRepository;
        this.entryRepository = entryRepository;
        this.audit = audit;
    }

    /**
     * @param allRounds also move the driver between the same two heats in every other practice and qualifying round
     *                  where both are still pending; otherwise the two races must be in the same round
     * @throws IllegalArgumentException if the races are the same, in different classes or events, finals, or (without
     *                                  {@code allRounds}) in different rounds
     * @throws StateConflictException   if either race has been called or started
     */
    public void moveEntry(Actor actor, Long raceId, Long entryId, Long targetRaceId, boolean allRounds) {
        Race source = raceRepository.getOrThrow(raceId);
        Race target = raceRepository.getOrThrow(targetRaceId);
        Round sourceRound = roundRepository.getOrThrow(source.getRoundId());
        Round targetRound = roundRepository.getOrThrow(target.getRoundId());
        if (source.getId().equals(target.getId())) {
            throw new IllegalArgumentException("Pick a different heat to move the driver to");
        }
        if (source.getFinalLetter() != null || target.getFinalLetter() != null) {
            throw new IllegalArgumentException("Drivers are moved between heats, not into or out of a final");
        }
        if (!Objects.equals(source.getEventClassId(), target.getEventClassId())
                || !Objects.equals(sourceRound.getEventId(), targetRound.getEventId())) {
            throw new IllegalArgumentException("A driver can only move between heats of the same class");
        }
        if (!allRounds && !source.getRoundId().equals(target.getRoundId())) {
            throw new IllegalArgumentException("Both heats must be in the same round");
        }
        requirePending(source);
        requirePending(target);
        requireMovable(source, target, raceEntryRepository.getByRaceIdAndEntryId(source.getId(), entryId));
        if (raceEntryRepository.findByRaceIdOrderByGridPosition(source.getId()).size() == 1) {
            throw new IllegalArgumentException(
                    "That is the only driver in the heat; abandon the heat instead of emptying it");
        }

        List<Race[]> pairs = new ArrayList<>();
        pairs.add(new Race[] {source, target});
        if (allRounds) {
            for (Round round : roundRepository.findByEventIdOrderBySequenceInEvent(sourceRound.getEventId())) {
                if (round.getId().equals(source.getRoundId())) {
                    continue;
                }
                Race from = heatOf(round, source);
                Race to = heatOf(round, target);
                if (from != null && to != null && from.getStatus() == RaceStatus.PENDING
                        && to.getStatus() == RaceStatus.PENDING && !from.isLocked() && !to.isLocked()
                        && raceEntryRepository.findByRaceIdAndEntryId(from.getId(), entryId)
                                .filter(e -> !e.isLocked() && !shiftsLocked(from, e)).isPresent()
                        && raceEntryRepository.findByRaceIdAndEntryId(to.getId(), entryId).isEmpty()
                        && raceEntryRepository.findByRaceIdOrderByGridPosition(from.getId()).size() > 1) {
                    pairs.add(new Race[] {from, to});
                }
            }
        }
        for (Race[] pair : pairs) {
            move(entryId, pair[0], pair[1]);
        }
        if (allRounds) {
            // Every later round's matching heats, also those the driver was not moved in, follow the numbers here
            for (Round round : roundRepository.findByEventIdOrderBySequenceInEvent(sourceRound.getEventId())) {
                if (round.getSequenceInEvent() > sourceRound.getSequenceInEvent()) {
                    copyCarNumbers(source, heatOf(round, source));
                    copyCarNumbers(target, heatOf(round, target));
                }
            }
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("entryId", entryId);
        after.put("fromHeat", source.getHeatNumber());
        after.put("toHeat", target.getHeatNumber());
        after.put("raceIds", pairs.stream().map(p -> p[0].getId()).toList());
        audit.entry(actor, "ENTRY_MOVED_HEAT").entity("race", source.getId()).race(source.getId())
                .event(sourceRound.getEventId())
                .summary("Moved entry " + entryId + " from heat " + source.getHeatNumber() + " to heat "
                        + target.getHeatNumber() + " in " + pairs.size() + (pairs.size() == 1 ? " round" : " rounds"))
                .after(after).record();
    }

    /**
     * Puts an entry that is in no heat yet, such as a walk-in added after the run order was generated, at the back
     * of a heat that has not been called. With {@code allRounds} it is also added to the same heat number in every
     * later practice and qualifying round of its class where that heat is still pending and the entry is not
     * already in the class's heats; rounds that have run are skipped quietly, and so are earlier rounds.
     *
     * <p>The entry goes last on the grid (when the heat has grid positions) and takes the next free car number in
     * the heat, the same number in every round where that is free. Nobody else is renumbered. Records
     * {@code ENTRY_ADDED_TO_HEAT} in the audit log.
     *
     * @throws EntityNotFoundException  if the race or entry does not exist
     * @throws IllegalArgumentException if the race is a final, or the entry is not a confirmed entry of the race's
     *                                  class and event
     * @throws StateConflictException   if the heat has been called or started, or the entry is already in a heat
     *                                  of this round
     */
    public void addEntry(Actor actor, Long raceId, Long entryId, boolean allRounds) {
        Race target = raceRepository.getOrThrow(raceId);
        Round targetRound = roundRepository.getOrThrow(target.getRoundId());
        Entry entry = entryRepository.getOrThrow(entryId);
        if (target.getFinalLetter() != null) {
            throw new IllegalArgumentException("A driver is added to a heat, not to a final");
        }
        if (!Objects.equals(entry.getEventId(), targetRound.getEventId())
                || !Objects.equals(entry.getEventClassId(), target.getEventClassId())) {
            throw new IllegalArgumentException("A driver can only be added to a heat of their own class");
        }
        if (entry.getStatus() != EntryStatus.CONFIRMED) {
            throw new IllegalArgumentException("Only a confirmed entry can be added to a heat");
        }
        requirePending(target);
        if (target.isLocked()) {
            throw new StateConflictException("Heat " + target.getHeatNumber() + " is locked");
        }
        if (inRoundAlready(target, entryId)) {
            throw new StateConflictException("The driver is already in a heat of this round");
        }

        int car = add(entryId, target, null);
        List<Long> raceIds = new ArrayList<>();
        raceIds.add(target.getId());
        if (allRounds) {
            for (Round round : roundRepository.findByEventIdOrderBySequenceInEvent(targetRound.getEventId())) {
                if (round.getId().equals(target.getRoundId())
                        || round.getSequenceInEvent() < targetRound.getSequenceInEvent()) {
                    continue;
                }
                Race to = heatOf(round, target);
                if (to != null && to.getStatus() == RaceStatus.PENDING && !to.isLocked()
                        && !inRoundAlready(to, entryId)) {
                    add(entryId, to, car);
                    raceIds.add(to.getId());
                }
            }
        }

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("entryId", entryId);
        after.put("heat", target.getHeatNumber());
        after.put("carNumber", car);
        after.put("raceIds", raceIds);
        audit.entry(actor, "ENTRY_ADDED_TO_HEAT").entity("race", target.getId()).race(target.getId())
                .event(targetRound.getEventId())
                .summary("Added entry " + entryId + " to heat " + target.getHeatNumber() + " in " + raceIds.size()
                        + (raceIds.size() == 1 ? " round" : " rounds"))
                .after(after).record();
    }

    /** Whether the entry is already in one of the heats of the race's round that belong to the race's class. */
    private boolean inRoundAlready(Race race, Long entryId) {
        return raceRepository.findByRoundIdOrderBySequenceInRound(race.getRoundId()).stream()
                .filter(r -> Objects.equals(r.getEventClassId(), race.getEventClassId()))
                .anyMatch(r -> raceEntryRepository.findByRaceIdAndEntryId(r.getId(), entryId).isPresent());
    }

    /**
     * Adds the entry at the back of the heat and returns its car number. In a heat with a grid the car number is the
     * grid place, as everywhere else; in a heat without one it is the preferred number if the heat has not got it,
     * otherwise the next free one.
     */
    private int add(Long entryId, Race to, Integer preferredCar) {
        List<RaceEntry> inHeat = raceEntryRepository.findByRaceIdOrderByGridPosition(to.getId());
        boolean hasGrid = inHeat.stream().anyMatch(e -> e.getGridPosition() != null);
        Integer grid = hasGrid
                ? inHeat.stream().map(RaceEntry::getGridPosition).filter(Objects::nonNull)
                        .mapToInt(Integer::intValue).max().orElse(0) + 1
                : null;
        int car = hasGrid ? grid
                : preferredCar != null && inHeat.stream().noneMatch(e -> preferredCar.equals(e.getCarNumber()))
                ? preferredCar
                : inHeat.stream().map(RaceEntry::getCarNumber).filter(Objects::nonNull)
                        .mapToInt(Integer::intValue).max().orElse(0) + 1;
        RaceEntry added = new RaceEntry();
        added.setRaceId(to.getId());
        added.setEntryId(entryId);
        added.setCarNumber(car);
        added.setGridPosition(grid);
        raceEntryRepository.save(added);
        return car;
    }

    private static void requirePending(Race race) {
        if (race.getStatus() != RaceStatus.PENDING) {
            throw new StateConflictException("Heat " + race.getHeatNumber()
                    + " has been called or started, so its drivers and grid can't be changed");
        }
    }

    /** The race of the same class and heat number as {@code like} in the given round, if the round has one. */
    private Race heatOf(Round round, Race like) {
        return raceRepository.findByRoundIdOrderBySequenceInRound(round.getId()).stream()
                .filter(r -> r.getFinalLetter() == null
                        && Objects.equals(r.getEventClassId(), like.getEventClassId())
                        && r.getHeatNumber() == like.getHeatNumber())
                .findFirst().orElse(null);
    }

    /**
     * Takes the driver out of {@code from}, closing the gap in its grid, and adds them to the end of {@code to},
     * whose grid positions are then 1 to N again. In a heat with a grid the car numbers follow the grid places, so
     * both heats are renumbered to match; a heat without grid positions is numbered 1 to N in its present car-number
     * order.
     */
    private void move(Long entryId, Race from, Race to) {
        RaceEntry moving = raceEntryRepository.getByRaceIdAndEntryId(from.getId(), entryId);
        if (raceEntryRepository.findByRaceIdAndEntryId(to.getId(), entryId).isPresent()) {
            throw new StateConflictException("The driver is already in heat " + to.getHeatNumber());
        }
        List<RaceEntry> target = raceEntryRepository.findByRaceIdOrderByGridPosition(to.getId());
        Integer kept = moving.getCarNumber();
        Integer car = kept;
        if (kept == null || target.stream().anyMatch(t -> kept.equals(t.getCarNumber()))) {
            car = target.stream().map(RaceEntry::getCarNumber).filter(Objects::nonNull)
                    .mapToInt(Integer::intValue).max().orElse(0) + 1;
        }
        Integer nextGrid = moving.getGridPosition() == null ? null
                : target.stream().map(RaceEntry::getGridPosition).filter(Objects::nonNull)
                        .mapToInt(Integer::intValue).max().orElse(0) + 1;
        moving.setRaceId(to.getId());
        moving.setGridPosition(nextGrid);
        moving.setCarNumber(car);
        raceEntryRepository.save(moving);

        List<RaceEntry> joined = new ArrayList<>(raceEntryRepository.findByRaceIdOrderByGridPosition(to.getId()));
        renumberGrid(joined);
        raceEntryRepository.saveAll(joined);

        List<RaceEntry> rest = new ArrayList<>(raceEntryRepository.findByRaceIdOrderByGridPosition(from.getId()));
        renumberGrid(rest);
        raceEntryRepository.saveAll(rest);
    }

    /**
     * Gives the cars of {@code like}, a heat of a later round that has no grid places, the numbers the same drivers
     * have in {@code reference}, so a driver keeps the number of their start position in the first round (the
     * number only changes at a reseed). Does nothing when the reference heat has no grid places, or the two heats
     * do not hold exactly the same drivers, or {@code like} has grid places of its own, is not pending or locked,
     * or holds a locked driver. Callers pass only heats of later rounds than the reference's.
     */
    private void copyCarNumbers(Race reference, Race like) {
        if (like == null || like.getStatus() != RaceStatus.PENDING || like.isLocked()) {
            return;
        }
        List<RaceEntry> from = raceEntryRepository.findByRaceIdOrderByGridPosition(reference.getId());
        List<RaceEntry> to = raceEntryRepository.findByRaceIdOrderByGridPosition(like.getId());
        if (from.isEmpty() || from.stream().anyMatch(e -> e.getGridPosition() == null)
                || to.stream().anyMatch(e -> e.getGridPosition() != null)
                || from.size() != to.size() || from.stream().anyMatch(e -> e.getCarNumber() == null)
                || to.stream().anyMatch(RaceEntry::isLocked)) {
            return;
        }
        Map<Long, Integer> numbers = new HashMap<>();
        from.forEach(e -> numbers.put(e.getEntryId(), e.getCarNumber()));
        if (!numbers.keySet().equals(to.stream().map(RaceEntry::getEntryId).collect(Collectors.toSet()))) {
            return;
        }
        to.forEach(e -> e.setCarNumber(numbers.get(e.getEntryId())));
        raceEntryRepository.saveAll(to);
    }

    private static final Comparator<RaceEntry> BY_CAR_NUMBER = Comparator
            .comparing(RaceEntry::getCarNumber, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(RaceEntry::getEntryId);

    /**
     * Makes the grid positions that are set run 1 to N in their present order, so a move leaves no gap or repeat,
     * and gives each of those cars the number of its grid place. Cars with no grid place (heats after the first of a
     * round have none) are then numbered on from there in their present car-number order, so a move never leaves a
     * repeat or a gap in a heat's numbers. A locked driver in a heat without grid places is not held in place: the
     * numbers close up behind a driver who leaves.
     */
    private static void renumberGrid(List<RaceEntry> entries) {
        int grid = 1;
        for (RaceEntry entry : entries.stream().filter(e -> e.getGridPosition() != null)
                .sorted(Comparator.comparing(RaceEntry::getGridPosition)).toList()) {
            entry.setGridPosition(grid);
            entry.setCarNumber(grid++);
        }
        int car = grid;
        for (RaceEntry entry : entries.stream().filter(e -> e.getGridPosition() == null)
                .sorted(BY_CAR_NUMBER).toList()) {
            entry.setCarNumber(car++);
        }
    }

    /**
     * Moves a driver to another place on the same pending heat's grid and renumbers the heat, so grid places and
     * car numbers both run 1 to N in the new order. The drivers between the old and new place shift by one. With
     * {@code allRounds} the same move is made in every other practice and qualifying round where the same heat of the
     * class is still pending and holds the driver.
     *
     * <p>Runs in one transaction on a request thread and records {@code RACE_GRID_CHANGED} with the order before
     * and after. A heat that has been called is locked, as it is for moving a driver between heats.
     *
     * @param targetPosition the new grid place, counted from 1; a place past the back puts the driver last
     * @throws EntityNotFoundException  if the race does not exist, or the driver is not in it
     * @throws IllegalArgumentException if the race is a final (finals have their own line-up editor) or has no grid
     *                                  positions
     * @throws StateConflictException   if the heat has been called or started
     */
    public void moveGridPosition(Actor actor, Long raceId, Long entryId, int targetPosition, boolean allRounds) {
        Race race = raceRepository.getOrThrow(raceId);
        Round round = roundRepository.getOrThrow(race.getRoundId());
        if (race.getFinalLetter() != null) {
            throw new IllegalArgumentException("Use the finals line-up to move a driver on a final's grid");
        }
        requirePending(race);
        if (race.isLocked()) {
            throw new StateConflictException("Heat " + race.getHeatNumber() + " is locked");
        }
        if (raceEntryRepository.getByRaceIdAndEntryId(race.getId(), entryId).isLocked()) {
            throw new StateConflictException("That driver is locked in place");
        }
        List<Race> heats = new ArrayList<>();
        List<Race> numberOnly = new ArrayList<>();
        heats.add(race);
        if (allRounds) {
            for (Round other : roundRepository.findByEventIdOrderBySequenceInEvent(round.getEventId())) {
                Race like = other.getId().equals(race.getRoundId()) ? null : heatOf(other, race);
                if (like != null && like.getStatus() == RaceStatus.PENDING && !like.isLocked()
                        && raceEntryRepository.findByRaceIdAndEntryId(like.getId(), entryId)
                                .filter(e -> !e.isLocked()).isPresent()
                        && keepsLockedPlaces(like, entryId, targetPosition)
                        && raceEntryRepository.findByRaceIdOrderByGridPosition(like.getId()).stream()
                        .allMatch(e -> e.getGridPosition() != null)) {
                    heats.add(like);
                } else if (like != null && other.getSequenceInEvent() > round.getSequenceInEvent()) {
                    numberOnly.add(like);
                }
            }
        }
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        int placed = targetPosition;
        for (Race heat : heats) {
            List<RaceEntry> order = new ArrayList<>(raceEntryRepository.findByRaceIdOrderByGridPosition(heat.getId()));
            if (order.isEmpty() || order.stream().anyMatch(e -> e.getGridPosition() == null)) {
                throw new IllegalArgumentException("Heat " + heat.getHeatNumber() + " has no grid places to change");
            }
            RaceEntry moving = raceEntryRepository.getByRaceIdAndEntryId(heat.getId(), entryId);
            before.put(String.valueOf(heat.getId()), describe(order));
            order.removeIf(e -> e.getEntryId().equals(entryId));
            int index = Math.max(0, Math.min(targetPosition - 1, order.size()));
            if (heat == race) {
                placed = index + 1;
            }
            order.add(index, moving);
            for (int i = 0; i < order.size(); i++) {
                RaceEntry e = order.get(i);
                if (e.isLocked() && !Objects.equals(e.getGridPosition(), i + 1)) {
                    throw new StateConflictException("That move would shift a driver who is locked at grid place "
                            + e.getGridPosition() + " in heat " + heat.getHeatNumber());
                }
            }
            int place = 1;
            for (RaceEntry e : order) {
                e.setGridPosition(place);
                e.setCarNumber(place++);
            }
            raceEntryRepository.saveAll(order);
            after.put(String.valueOf(heat.getId()), describe(order));
        }
        numberOnly.forEach(like -> copyCarNumbers(race, like));
        audit.entry(actor, "RACE_GRID_CHANGED").entity("race", race.getId()).race(race.getId())
                .event(round.getEventId())
                .summary("Moved entry " + entryId + " to grid place " + placed + " in heat "
                        + race.getHeatNumber() + " in " + heats.size() + (heats.size() == 1 ? " round" : " rounds"))
                .before(before).after(after).record();
    }

    /** One staged change for {@link #apply}: a move to another heat, or to another grid place in the same heat. */
    public record Step(Kind kind, Long raceId, Long entryId, Long targetRaceId, Integer targetPosition,
                       boolean allRounds) {
        /** What a step does. */
        public enum Kind { MOVE_HEAT, MOVE_GRID }
    }

    /**
     * Makes the staged changes of the heat organiser in order, in this one transaction: if any step is refused (a
     * heat called since the draft was made, a lock, a driver moved by someone else) the whole list is rolled back and
     * the refusal is thrown, so a draft is applied completely or not at all. Each step is audited as it would be
     * alone.
     *
     * @throws IllegalArgumentException as the step's own method does, or for a step without what its kind needs
     * @throws StateConflictException   as the step's own method does
     */
    public void apply(Actor actor, List<Step> steps) {
        for (Step step : steps) {
            switch (step.kind()) {
                case MOVE_HEAT -> {
                    if (step.targetRaceId() == null) {
                        throw new IllegalArgumentException("A move to another heat needs the heat to move to");
                    }
                    moveEntry(actor, step.raceId(), step.entryId(), step.targetRaceId(), step.allRounds());
                }
                case MOVE_GRID -> {
                    if (step.targetPosition() == null) {
                        throw new IllegalArgumentException("A grid change needs the place to move to");
                    }
                    moveGridPosition(actor, step.raceId(), step.entryId(), step.targetPosition(), step.allRounds());
                }
            }
        }
    }

    /**
     * Locks or unlocks a whole heat ({@code entryId} null) or one driver's place in it, so moves and grid changes
     * leave it alone (#1119). Applies to this race only. Audited as {@code HEAT_LOCK_CHANGED}.
     *
     * @throws EntityNotFoundException  if the race does not exist, or the driver is not in it
     * @throws IllegalArgumentException if the race is a final
     * @throws StateConflictException   if the heat has been called or started
     */
    public void setLocked(Actor actor, Long raceId, Long entryId, boolean locked) {
        Race race = raceRepository.getOrThrow(raceId);
        Round round = roundRepository.getOrThrow(race.getRoundId());
        if (race.getFinalLetter() != null) {
            throw new IllegalArgumentException("Heats are locked, not finals");
        }
        requirePending(race);
        if (entryId == null) {
            race.setLocked(locked);
            raceRepository.save(race);
        } else {
            RaceEntry entry = raceEntryRepository.getByRaceIdAndEntryId(raceId, entryId);
            entry.setLocked(locked);
            raceEntryRepository.save(entry);
        }
        audit.entry(actor, "HEAT_LOCK_CHANGED").entity("race", race.getId()).race(race.getId())
                .event(round.getEventId())
                .summary((locked ? "Locked " : "Unlocked ")
                        + (entryId == null ? "heat " + race.getHeatNumber()
                        : "entry " + entryId + " in heat " + race.getHeatNumber()))
                .after(entryId == null ? Map.of("locked", locked) : Map.of("locked", locked, "entryId", entryId)).record();
    }

    /**
     * Refuses a move out of {@code source} into {@code target} when either heat is locked, the driver is locked, or
     * taking the driver out would close a gap in front of a locked driver and shift their grid place.
     */
    private void requireMovable(Race source, Race target, RaceEntry moving) {
        if (source.isLocked() || target.isLocked()) {
            throw new StateConflictException("Heat " + (source.isLocked() ? source : target).getHeatNumber()
                    + " is locked");
        }
        if (moving.isLocked()) {
            throw new StateConflictException("That driver is locked in place");
        }
        if (shiftsLocked(source, moving)) {
            throw new StateConflictException("Taking that driver out would shift a driver who is locked in heat "
                    + source.getHeatNumber());
        }
    }

    /**
     * Whether putting the driver at {@code targetPosition} in the heat would leave every locked driver on their own
     * grid place. A sibling round where it would not is skipped quietly, as for a move between heats.
     */
    private boolean keepsLockedPlaces(Race heat, Long entryId, int targetPosition) {
        List<RaceEntry> order = new ArrayList<>(raceEntryRepository.findByRaceIdOrderByGridPosition(heat.getId()));
        RaceEntry moving = order.stream().filter(e -> e.getEntryId().equals(entryId)).findFirst().orElse(null);
        if (moving == null) {
            return false;
        }
        order.remove(moving);
        order.add(Math.max(0, Math.min(targetPosition - 1, order.size())), moving);
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).isLocked() && !Objects.equals(order.get(i).getGridPosition(), i + 1)) {
                return false;
            }
        }
        return true;
    }

    /** Whether removing the driver from the heat would move the grid place of a locked driver behind them. */
    private boolean shiftsLocked(Race heat, RaceEntry moving) {
        if (moving.getGridPosition() == null) {
            return false;
        }
        return raceEntryRepository.findByRaceIdOrderByGridPosition(heat.getId()).stream()
                .anyMatch(e -> e.isLocked() && e.getGridPosition() != null
                        && e.getGridPosition() > moving.getGridPosition());
    }

    /** The grid as "entryId:carNumber" in grid order, for the audit row. */
    private static List<String> describe(List<RaceEntry> order) {
        return order.stream().map(e -> e.getEntryId() + ":" + e.getCarNumber()).toList();
    }
}
