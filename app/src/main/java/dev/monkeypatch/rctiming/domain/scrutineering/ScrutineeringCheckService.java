package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Records scrutineering checks and works out where an entry stands (#1156). A check is only ever added, so a recheck
 * after a car change is a new row and the history is kept. Runs on the write connection in the caller's request.
 *
 * <p>An entry is <em>cleared for a race</em> when every checklist item that applies to it (all the items for everyone, and
 * the random ones it is picked for in the race's round) has a pass that still counts: the latest pre-race check of the item is a PASS, recorded for this race if the item's pass lasts for one
 * heat, or any time if it lasts for the meeting. A latest FAIL means the entry is <em>failed</em>, which also keeps it from being cleared.
 */
@Service
@Transactional
public class ScrutineeringCheckService {

    /** Where one checklist item stands for one entry. */
    public enum ItemState { PASSED, FAILED, UNCHECKED }

    /** One item of an entry's checklist, where it stands, and whether it is needed for this race (a random item only if the entry is picked). */
    public record ItemStatus(ScrutineeringItem item, ItemState state, String note, boolean required) {}

    private final ScrutineeringCheckRepository checks;
    private final ScrutineeringChecklistService checklists;
    private final EntryRepository entries;
    private final AuditService audit;
    private final EventRepository events;
    private final ScrutineeringPickService pickService;
    private final RaceRepository races;
    private final RoundRepository rounds;
    private final ExperimentalSettingsService experiments;
    private final ScrutineeringFlagRepository flags;
    private final RaceEntryRepository raceEntries;
    private final Clock clock;

    @Autowired
    public ScrutineeringCheckService(ScrutineeringCheckRepository checks, ScrutineeringChecklistService checklists,
                                     EntryRepository entries, AuditService audit, EventRepository events,
                                     ExperimentalSettingsService experiments, ScrutineeringPickService pickService,
                                     RaceRepository races, RoundRepository rounds,
                                     ScrutineeringFlagRepository flags,
                                     RaceEntryRepository raceEntries) {
        this(checks, checklists, entries, audit, events, experiments, pickService, races, rounds, flags, raceEntries,
                Clock.systemUTC());
    }

    ScrutineeringCheckService(ScrutineeringCheckRepository checks, ScrutineeringChecklistService checklists,
                              EntryRepository entries, AuditService audit, EventRepository events,
                              ExperimentalSettingsService experiments, ScrutineeringPickService pickService,
                              RaceRepository races, RoundRepository rounds, ScrutineeringFlagRepository flags,
                              RaceEntryRepository raceEntries, Clock clock) {
        this.checks = checks;
        this.checklists = checklists;
        this.entries = entries;
        this.audit = audit;
        this.events = events;
        this.pickService = pickService;
        this.races = races;
        this.rounds = rounds;
        this.experiments = experiments;
        this.flags = flags;
        this.raceEntries = raceEntries;
        this.clock = clock;
    }

    /**
     * Records one check for an entry in the window of a race. 404 if the entry does not exist; 409 if the event
     * does not collect scrutineering (the experiment is off or the event's mode is Off) or the item is not on the
     * entry's class checklist.
     */
    public ScrutineeringCheck record(Actor actor, Long entryId, Long itemId, Long raceId,
                                     ScrutineeringResult result, boolean postRace, String note) {
        Entry entry = entries.getOrThrow(entryId);
        if (!collects(entry)) {
            throw new StateConflictException("This event is not collecting scrutineering checks");
        }
        if (postRace && raceId == null) {
            throw new StateConflictException("A post-race check is for a finished race");
        }
        if (raceId != null) {
            Race race = races.findById(raceId)
                    .orElseThrow(() -> new EntityNotFoundException("No race " + raceId));
            Long raceEventId = rounds.getOrThrow(race.getRoundId()).getEventId();
            if (!raceEventId.equals(entry.getEventId())) {
                throw new StateConflictException("That race is not in the entry's event");
            }
            if (postRace && race.getStatus() != RaceStatus.FINISHED) {
                throw new StateConflictException("A post-race check is for a finished race");
            }
        }
        ScrutineeringItem item = checklistOf(entry).stream().filter(i -> i.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new StateConflictException("That item is not on this entry's checklist"));
        if (item.isPostRace() != postRace) {
            throw new StateConflictException(postRace ? "That item is not checked after the race"
                    : "That item is checked after the race, not before");
        }
        if (postRace && raceEntries.findByRaceIdAndEntryId(raceId, entryId).isEmpty()) {
            throw new StateConflictException("That entry was not in the race");
        }
        ScrutineeringCheck check = new ScrutineeringCheck();
        check.setItemId(item.getId());
        check.setEntryId(entryId);
        check.setRaceId(raceId);
        check.setResult(result);
        check.setPostRace(postRace);
        check.setNote(note == null || note.isBlank() ? null : note.strip());
        check.setCheckedBy(actor.userId());
        check.setCheckedAt(clock.instant());
        ScrutineeringCheck saved = checks.save(check);
        audit.entry(actor, "SCRUTINEERING_CHECK_RECORDED").entity("entry", entryId).event(entry.getEventId())
                .summary((postRace ? "Post-race check " : "Check ") + item.getName() + ": " + result)
                .after(result.name()).record();
        if (postRace && result == ScrutineeringResult.FAIL) {
            flagFailedPostRaceCheck(actor, entry, item, raceId, saved.getNote());
        }
        return saved;
    }

    /**
     * A failed post-race check raises one flag per entry and race for a referee or the race director to decide
     * (BRCA 17.14); a second failed item on the same race is added to the open flag's reason, not raised again.
     */
    private void flagFailedPostRaceCheck(Actor actor, Entry entry, ScrutineeringItem item, Long raceId, String note) {
        String line = item.getName() + (note == null ? "" : " (" + note + ")");
        ScrutineeringFlag open = flags.findOpen(entry.getId(), ScrutineeringFlagKind.POST_RACE, raceId).orElse(null);
        if (open != null) {
            if (open.getReason() != null && open.getReason().contains(line)) {
                return;
            }
            String joined = open.getReason() == null ? line : open.getReason() + "; " + line;
            open.setReason(joined.length() > 500 ? joined.substring(0, 500) : joined);
            flags.save(open);
            return;
        }
        ScrutineeringFlag flag = new ScrutineeringFlag();
        flag.setEventId(entry.getEventId());
        flag.setEntryId(entry.getId());
        flag.setRaceId(raceId);
        flag.setKind(ScrutineeringFlagKind.POST_RACE);
        flag.setReason(line.length() > 500 ? line.substring(0, 500) : line);
        flag.setRaisedBy(actor.userId());
        flag.setRaisedAt(clock.instant());
        ScrutineeringFlag saved = flags.save(flag);
        audit.entry(actor, "SCRUTINEERING_FLAG_RAISED").entity("scrutineering_flag", saved.getId())
                .event(entry.getEventId()).race(raceId)
                .summary("Failed post-race check, waiting for a referee or the race director: " + line).record();
    }

    /**
     * Where each post-race item of the entry's checklist stands for a finished race: the latest post-race check
     * recorded for that race. Empty when the event does not collect.
     */
    public List<ItemStatus> postRaceStatusFor(Long entryId, Long raceId) {
        Entry entry = entries.getOrThrow(entryId);
        if (!collects(entry)) {
            return List.of();
        }
        List<ScrutineeringCheck> history = checks.findByEntryId(entryId);
        // A restarted race is a new run: post-race checks from before it started again do not count
        Instant runStart = races.findById(raceId).map(Race::getStartedAt).orElse(null);
        List<ItemStatus> statuses = new ArrayList<>();
        for (ScrutineeringItem item : checklistOf(entry)) {
            if (!item.isPostRace()) {
                continue;
            }
            ScrutineeringCheck latest = null;
            for (ScrutineeringCheck c : history) {
                if (c.getItemId().equals(item.getId()) && c.isPostRace() && raceId.equals(c.getRaceId())
                        && (runStart == null || !c.getCheckedAt().isBefore(runStart))) {
                    latest = c;
                }
            }
            statuses.add(new ItemStatus(item, stateOf(latest), latest == null ? null : latest.getNote(), true));
        }
        return statuses;
    }

    /** Where each item of the entry's checklist stands for the race, in checklist order. */
    public List<ItemStatus> statusFor(Long entryId, Long raceId) {
        Entry entry = entries.getOrThrow(entryId);
        List<ScrutineeringCheck> history = checks.findByEntryId(entryId);
        if (!collects(entry)) {
            return List.of();
        }
        List<ItemStatus> statuses = new ArrayList<>();
        for (ScrutineeringItem item : checklistOf(entry)) {
            if (item.isPostRace()) {
                continue;
            }
            ScrutineeringCheck latest = null;
            for (ScrutineeringCheck c : history) {
                if (c.getItemId().equals(item.getId()) && !c.isPostRace() && countsFor(item, c, raceId)) {
                    latest = c;
                }
            }
            statuses.add(new ItemStatus(item, stateOf(latest), latest == null ? null : latest.getNote(),
                    isRequired(item, entryId, raceId)));
        }
        return statuses;
    }

    /** True when every item needed for the race (all the items for everyone, the random ones the entry is picked for) counts as passed. */
    public boolean isCleared(Long entryId, Long raceId) {
        return statusFor(entryId, raceId).stream()
                .filter(ItemStatus::required)
                .allMatch(s -> s.state() == ItemState.PASSED);
    }

    /** True when the experiment is on and the entry's event has scrutineering switched on. */
    boolean collects(Entry entry) {
        return experiments.isOn("scrutineering") && events.getOrThrow(entry.getEventId()).getScrutineeringMode().collects();
    }

    /**
     * Like {@link #isCleared} but an entry with no class, or whose class has no checklist, is cleared: there is
     * nothing to check, so it never holds a heat.
     */
    public boolean isClearedOrUnchecklisted(Long entryId, Long raceId) {
        Entry entry = entries.getOrThrow(entryId);
        return entry.getEventClassId() == null || isCleared(entryId, raceId);
    }

    private List<ScrutineeringItem> checklistOf(Entry entry) {
        if (entry.getEventClassId() == null) {
            throw new EntityNotFoundException("The entry has no class, so it has no checklist");
        }
        return checklists.forEventClass(entry.getEventClassId());
    }

    /** An item for everyone is always needed; a random one only if the entry is picked in the race's round. */
    private boolean isRequired(ScrutineeringItem item, Long entryId, Long raceId) {
        if (item.getApplies() == ScrutineeringApplies.ALL) {
            return true;
        }
        if (raceId == null) {
            return false;
        }
        Race race = races.findById(raceId).orElse(null);
        return race != null && pickService.isPicked(race.getRoundId(), item.getId(), entryId);
    }

    /**
     * Whether a check is the kind that speaks for this race: a pass or fail of a once-per-meeting item counts
     * everywhere, one of an every-heat item only in the race it was recorded for, so checking a later heat never
     * changes what an earlier heat shows.
     */
    private static boolean countsFor(ScrutineeringItem item, ScrutineeringCheck check, Long raceId) {
        return item.getCarryOver() == ScrutineeringCarryOver.ONCE
                || (raceId != null && raceId.equals(check.getRaceId()));
    }

    private static ItemState stateOf(ScrutineeringCheck latest) {
        if (latest == null) {
            return ItemState.UNCHECKED;
        }
        return latest.getResult() == ScrutineeringResult.FAIL ? ItemState.FAILED : ItemState.PASSED;
    }
}
