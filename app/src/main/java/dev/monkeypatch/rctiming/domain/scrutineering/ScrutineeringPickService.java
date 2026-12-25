package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * Random scrutineering picks (#1156). A checklist item set to Random is drawn once per round, for all the round's
 * heats of a class together, at the item's percentage (at least one driver). The draw happens the first time the
 * round's checks are looked at, and is remembered, so it is never repeated by accident. Officials can redraw an item
 * or add a driver by hand, for example when a picked driver has left. Runs on the write connection in the caller's
 * transaction.
 */
@Service
@Transactional
public class ScrutineeringPickService {

    private final ScrutineeringPickRepository picks;
    private final ScrutineeringChecklistService checklists;
    private final RaceRepository races;
    private final RaceEntryRepository raceEntries;
    private final AuditService audit;
    private final RoundRepository rounds;
    private final EventRepository events;
    private final ExperimentalSettingsService experiments;
    private final RandomGenerator random;

    @Autowired
    public ScrutineeringPickService(ScrutineeringPickRepository picks, ScrutineeringChecklistService checklists,
                                    RaceRepository races, RaceEntryRepository raceEntries, AuditService audit,
                                    RoundRepository rounds, EventRepository events,
                                    ExperimentalSettingsService experiments) {
        // SecureRandom, not RandomGenerator.getDefault(): the installers' trimmed Java runtime has no jdk.random module
        this(picks, checklists, races, raceEntries, audit, rounds, events, experiments,
                new java.security.SecureRandom());
    }

    ScrutineeringPickService(ScrutineeringPickRepository picks, ScrutineeringChecklistService checklists,
                             RaceRepository races, RaceEntryRepository raceEntries, AuditService audit,
                             RoundRepository rounds, EventRepository events,
                             ExperimentalSettingsService experiments, RandomGenerator random) {
        this.picks = picks;
        this.checklists = checklists;
        this.races = races;
        this.raceEntries = raceEntries;
        this.audit = audit;
        this.rounds = rounds;
        this.events = events;
        this.experiments = experiments;
        this.random = random;
    }

    /** Draws every random item of the round that has not been drawn yet. Safe to call again. */
    public void ensureDrawn(Long roundId) {
        for (Map.Entry<Long, Set<Long>> group : driversByClass(roundId).entrySet()) {
            for (ScrutineeringItem item : checklists.forEventClass(group.getKey())) {
                if (item.getApplies() == ScrutineeringApplies.RANDOM && !picks.isDrawn(roundId, item.getId())) {
                    draw(roundId, item, group.getValue());
                }
            }
        }
    }

    /** Every pick of the round, drawing it first if it has not been. */
    public List<ScrutineeringPick> picksOf(Long roundId) {
        requireCollecting(roundId);
        ensureDrawn(roundId);
        return picks.findByRoundId(roundId);
    }

    /** True if the entry is picked for the item in the round, drawing the round first if it has not been. */
    public boolean isPicked(Long roundId, Long itemId, Long entryId) {
        ensureDrawn(roundId);
        return picks.isPicked(roundId, itemId, entryId);
    }

    /** Throws the item's picks away and draws again. Audited. */
    public void redraw(Actor actor, Long roundId, Long itemId) {
        requireCollecting(roundId);
        ensureDrawn(roundId);
        for (Map.Entry<Long, Set<Long>> group : driversByClass(roundId).entrySet()) {
            for (ScrutineeringItem item : checklists.forEventClass(group.getKey())) {
                if (item.getId().equals(itemId) && item.getApplies() == ScrutineeringApplies.RANDOM) {
                    picks.deleteByRoundIdAndItemId(roundId, itemId);
                    draw(roundId, item, group.getValue());
                    audit.entry(actor, "SCRUTINEERING_REDRAWN").entity("round", roundId)
                            .summary("Redrew the random picks of " + item.getName() + " for round " + roundId).record();
                    return;
                }
            }
        }
        throw new StateConflictException("That is not a random item of this round");
    }

    /** Picks one more driver for a random item by hand. 409 if the item is not a random one of the entry's class. */
    public void add(Actor actor, Long roundId, Long itemId, Long entryId) {
        requireCollecting(roundId);
        ensureDrawn(roundId);
        if (picks.isPicked(roundId, itemId, entryId)) {
            return;
        }
        boolean valid = driversByClass(roundId).entrySet().stream()
                .filter(g -> g.getValue().contains(entryId))
                .flatMap(g -> checklists.forEventClass(g.getKey()).stream())
                .anyMatch(i -> i.getId().equals(itemId) && i.getApplies() == ScrutineeringApplies.RANDOM);
        if (!valid) {
            throw new StateConflictException("That driver is not in this round, or the item is not random");
        }
        save(roundId, itemId, entryId);
        audit.entry(actor, "SCRUTINEERING_PICK_ADDED").entity("entry", entryId)
                .summary("Added a driver to the random picks of item " + itemId + " in round " + roundId).record();
    }

    /** 409 unless the experiment is on and the round's event collects checks, so a draw never happens for an event that does not. */
    private void requireCollecting(Long roundId) {
        Long eventId = rounds.getOrThrow(roundId).getEventId();
        if (!experiments.isOn("scrutineering") || !events.getOrThrow(eventId).getScrutineeringMode().collects()) {
            throw new StateConflictException("This event is not collecting scrutineering checks");
        }
    }

    private void draw(Long roundId, ScrutineeringItem item, Set<Long> drivers) {
        List<Long> pool = new ArrayList<>(drivers);
        int count = pool.isEmpty() ? 0
                : Math.min(pool.size(), Math.max(1, (int) Math.round(pool.size() * item.getRandomPercent() / 100.0)));
        for (int i = 0; i < count; i++) {
            save(roundId, item.getId(), pool.remove(random.nextInt(pool.size())));
        }
        picks.markDrawn(roundId, item.getId());
    }

    private void save(Long roundId, Long itemId, Long entryId) {
        ScrutineeringPick pick = new ScrutineeringPick();
        pick.setRoundId(roundId);
        pick.setItemId(itemId);
        pick.setEntryId(entryId);
        picks.save(pick);
    }

    /** The drivers of the round who are not do-not-starts, per event class, in grid order. */
    private Map<Long, Set<Long>> driversByClass(Long roundId) {
        Map<Long, Set<Long>> byClass = new LinkedHashMap<>();
        for (Race race : races.findByRoundIdOrderBySequenceInRound(roundId)) {
            if (race.getEventClassId() == null) {
                continue;
            }
            Set<Long> set = byClass.computeIfAbsent(race.getEventClassId(), k -> new LinkedHashSet<>());
            for (RaceEntry re : raceEntries.findByRaceIdOrderByGridPosition(race.getId())) {
                if (!re.isDns()) {
                    set.add(re.getEntryId());
                }
            }
        }
        return byClass;
    }
}
