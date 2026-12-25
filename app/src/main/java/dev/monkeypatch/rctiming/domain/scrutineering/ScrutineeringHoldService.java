package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Holds the start of a heat for scrutineering (#1156). The hold is a flag on the race ({@code scrutineering_hold}),
 * not a race state, so the race state machine is unchanged: the race stays in GRID and Start is refused while the flag
 * is set. It only ever applies while the {@code scrutineering} experiment is on and the event's mode is Hold.
 *
 * <p>The flag is set when the grid is called with unchecked drivers ({@link #applyOnGrid}) or by hand
 * ({@link #hold}); it clears by itself when the last check is recorded ({@link #releaseIfCleared}), or when a race
 * director, referee or admin releases it, giving a reason if drivers are still unchecked ({@link #release}). Every
 * manual hold and release is audited. Runs in the caller's transaction on the write connection.
 */
@Service
@Transactional
public class ScrutineeringHoldService {

    /** How the refusal of a held start begins; auto run recognises it to say when the checks are done. */
    public static final String HELD_MESSAGE_PREFIX = "Held for scrutineering: ";

    /** Whether a race is held and which entries on its grid are not yet cleared. */
    public record HoldState(boolean held, List<Long> uncheckedEntryIds) {}

    private final RaceRepository races;
    private final RoundRepository rounds;
    private final RaceEntryRepository raceEntries;
    private final EventRepository events;
    private final ScrutineeringCheckService checks;
    private final ExperimentalSettingsService experiments;
    private final AuditService audit;
    private final ScrutineeringFlagRepository flags;

    public ScrutineeringHoldService(RaceRepository races, RoundRepository rounds, RaceEntryRepository raceEntries,
                                    EventRepository events, ScrutineeringCheckService checks,
                                    ExperimentalSettingsService experiments, AuditService audit,
                                    ScrutineeringFlagRepository flags) {
        this.races = races;
        this.rounds = rounds;
        this.raceEntries = raceEntries;
        this.events = events;
        this.checks = checks;
        this.experiments = experiments;
        this.audit = audit;
        this.flags = flags;
    }

    /** The race's hold and who is unchecked, for race control. 404 for an unknown race. */
    @Transactional(readOnly = true)
    public HoldState state(long raceId) {
        Race race = races.getOrThrow(raceId);
        return new HoldState(isHeld(race), uncleared(race));
    }

    /** True when the race's start is held: the flag is set, the race is on the grid and the event still holds for scrutineering. */
    @Transactional(readOnly = true)
    public boolean isHeld(Race race) {
        return race.isScrutineeringHold() && race.getStatus() == RaceStatus.GRID && holdsEnabled(race);
    }

    /** Refuses the start (HTTP 409) while the race is held. Called by the state machine before a first start. */
    public void requireNotHeld(Race race) {
        if (isHeld(race)) {
            throw new IllegalStateTransitionException(HELD_MESSAGE_PREFIX + uncleared(race).size()
                    + " driver(s) not yet checked. Finish the checks or release the hold.");
        }
    }

    /**
     * Sets or clears the flag as the grid is called: on when the event holds and any driver is not cleared. The caller
     * saves the race. Does nothing for an event that does not hold.
     */
    public void applyOnGrid(Race race) {
        race.setScrutineeringHold(holdsEnabled(race) && !uncleared(race).isEmpty());
    }

    /** Holds a race on the grid by hand. 409 if it is not on the grid or the event does not hold. Audited. */
    public void hold(Actor actor, long raceId) {
        Race race = races.getOrThrow(raceId);
        if (race.getStatus() != RaceStatus.GRID || !holdsEnabled(race)) {
            throw new StateConflictException("Only a race on the grid, in an event that holds for scrutineering, can be held");
        }
        if (!race.isScrutineeringHold()) {
            race.setScrutineeringHold(true);
            races.save(race);
            audit.entry(actor, "SCRUTINEERING_HOLD_SET").entity("race", raceId).race(raceId)
                    .event(eventOf(race).getId()).summary("Held race " + raceId + " for scrutineering").record();
        }
    }

    /**
     * Releases the hold. If drivers are still unchecked, a reason is required (409 when blank) and is
     * kept in the audit log as the override. Does nothing when the race is not held.
     */
    public void release(Actor actor, long raceId, String reason) {
        Race race = races.getOrThrow(raceId);
        if (!race.isScrutineeringHold()) {
            return;
        }
        List<Long> open = uncleared(race);
        boolean overridden = !open.isEmpty();
        if (overridden && (reason == null || reason.isBlank())) {
            throw new StateConflictException("Give a reason to start with " + open.size() + " driver(s) unchecked");
        }
        race.setScrutineeringHold(false);
        races.save(race);
        audit.entry(actor, overridden ? "SCRUTINEERING_HOLD_OVERRIDDEN" : "SCRUTINEERING_HOLD_RELEASED")
                .entity("race", raceId).race(raceId).event(eventOf(race).getId())
                .summary(overridden ? "Released the scrutineering hold on race " + raceId + " with "
                        + open.size() + " driver(s) unchecked: " + reason.strip()
                        : "Released the scrutineering hold on race " + raceId)
                .record();
    }

    /**
     * Called when a race is restarted: the run a post-race check was about is thrown away (with its penalties), so the
     * race's post-race flags are dismissed with a note and cannot void or penalise the re-run (#1161). Post-race
     * checks recorded before the re-run starts are ignored by {@code ScrutineeringCheckService#postRaceStatusFor}.
     * Runs in the restart's transaction.
     *
     * @param at when the restart happened, from the caller's clock
     */
    public void onRestart(long raceId, java.time.Instant at) {
        flags.dismissPostRaceFlags(raceId, "Race restarted", at);
    }

    /** Clears the flag on its own once every driver is cleared; called after a check is recorded. */
    public void releaseIfCleared(long raceId) {
        Race race = races.getOrThrow(raceId);
        if (race.isScrutineeringHold() && uncleared(race).isEmpty()) {
            race.setScrutineeringHold(false);
            races.save(race);
        }
    }

    /**
     * Holds every race on the grid that the entry is in, when the event holds. Called when an official flags the
     * entry for a recheck, so a heat already called cannot start with that car (#1161). Does nothing for an event
     * that does not hold.
     */
    public void holdGridRacesOf(long entryId) {
        for (long raceId : flags.findGridRaceIdsOfEntry(entryId)) {
            Race race = races.getOrThrow(raceId);
            if (holdsEnabled(race) && !race.isScrutineeringHold()) {
                race.setScrutineeringHold(true);
                races.save(race);
            }
        }
    }

    /** Lifts the hold of every grid race the entry is in that has nobody left unchecked; called when a recheck is cleared. */
    public void releaseGridRacesOf(long entryId) {
        flags.findGridRaceIdsOfEntry(entryId).forEach(this::releaseIfCleared);
    }

    /**
     * The entries on the race's grid, not counting do-not-starts, that are not yet cleared for it: the ones with a
     * checklist item still unchecked or failed, and the ones an official has flagged for a recheck that no scrutineer
     * has cleared yet.
     */
    @Transactional(readOnly = true)
    public List<Long> uncleared(Race race) {
        List<Long> recheck = flags.findOpenRecheckEntryIds(rounds.getOrThrow(race.getRoundId()).getEventId());
        return raceEntries.findByRaceIdOrderByGridPosition(race.getId()).stream()
                .filter(re -> !re.isDns())
                .map(RaceEntry::getEntryId)
                .filter(entryId -> recheck.contains(entryId) || !checks.isClearedOrUnchecklisted(entryId, race.getId()))
                .toList();
    }

    /**
     * Whether this race can be held: the experiment is on, the event holds, and the race is not practice. Checks are
     * for every non-practice heat (Dave, November), and the scrutineer screen lists none for practice, so a held
     * practice heat could never be cleared.
     */
    private boolean holdsEnabled(Race race) {
        return experiments.isOn("scrutineering") && eventOf(race).getScrutineeringMode().holds()
                && rounds.getOrThrow(race.getRoundId()).getType() != RoundType.PRACTICE;
    }

    private Event eventOf(Race race) {
        return events.getOrThrow(rounds.getOrThrow(race.getRoundId()).getEventId());
    }
}
