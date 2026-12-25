package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceAuditLabels;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.resultsexport.FinishedRaceCorrected;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides scrutineering flags (#1161). Two kinds exist (see {@link ScrutineeringFlagKind}):
 * <ul>
 *   <li>A <b>post-race</b> flag is raised by {@link ScrutineeringCheckService} when a post-race check fails. A referee
 *       or the race director (either one) {@linkplain #confirm confirms} it, which voids the entry's result in that
 *       race (BRCA 17.14), or {@linkplain #dismiss dismisses} it. Nothing is voided before somebody confirms.</li>
 *   <li>A <b>recheck</b> flag is {@linkplain #raiseRecheck raised} by a referee or the race director and keeps the
 *       entry from starting until a scrutineer {@linkplain #clear clears} it, or an official dismisses it.</li>
 * </ul>
 * A confirmed or reversed void publishes {@link FinishedRaceCorrected}, so the stored result, championship points and
 * the results export are rebuilt: the voided entry is listed last with no laps, as a car that did not start (see
 * {@code ResultSnapshotService}). Every decision is audited. Runs in the caller's request transaction on the write
 * connection; failures are HTTP 404 (unknown flag) or 409 (wrong state).
 */
@Service
@Transactional
public class ScrutineeringFlagService {

    private final ScrutineeringFlagRepository flags;
    private final ScrutineeringCheckService checks;
    private final ScrutineeringHoldService holds;
    private final EntryRepository entries;
    private final RaceRepository races;
    private final AuditService audit;
    private final ApplicationEventPublisher publisher;
    private final RaceAuditLabels labels;
    private final Clock clock;

    @Autowired
    public ScrutineeringFlagService(ScrutineeringFlagRepository flags, ScrutineeringCheckService checks,
                                    ScrutineeringHoldService holds, EntryRepository entries, RaceRepository races,
                                    AuditService audit, ApplicationEventPublisher publisher,
                                    RaceAuditLabels labels) {
        this(flags, checks, holds, entries, races, audit, publisher, labels, Clock.systemUTC());
    }

    ScrutineeringFlagService(ScrutineeringFlagRepository flags, ScrutineeringCheckService checks,
                             ScrutineeringHoldService holds, EntryRepository entries, RaceRepository races,
                             AuditService audit, ApplicationEventPublisher publisher, RaceAuditLabels labels,
                             Clock clock) {
        this.flags = flags;
        this.checks = checks;
        this.holds = holds;
        this.entries = entries;
        this.races = races;
        this.audit = audit;
        this.publisher = publisher;
        this.labels = labels;
        this.clock = clock;
    }

    /** A flag with the names an official reads it by: the driver, and the race a post-race flag is about. */
    public record FlagView(ScrutineeringFlag flag, String driver, String race) {}

    /** Every flag of the event, newest first, with the driver's and race's names. */
    @Transactional(readOnly = true)
    public List<FlagView> flagsOf(long eventId) {
        return flags.findByEventId(eventId).stream()
                .map(f -> new FlagView(f, labels.driver(f.getEntryId()),
                        f.getRaceId() == null ? null : labels.race(f.getRaceId())))
                .toList();
    }

    /** The flag as {@link #flagsOf} shows it, for the answer to a decision. */
    @Transactional(readOnly = true)
    public FlagView view(ScrutineeringFlag f) {
        return new FlagView(f, labels.driver(f.getEntryId()), f.getRaceId() == null ? null : labels.race(f.getRaceId()));
    }

    /**
     * Flags an entry for a recheck. A heat on the grid with the entry in it is held at once, so it cannot start
     * before a scrutineer has looked at the car. 409 if the event is not collecting checks; a car that already has an
     * open recheck is left as it is.
     */
    public ScrutineeringFlag raiseRecheck(Actor actor, long entryId, String reason) {
        Entry entry = entries.getOrThrow(entryId);
        if (!checks.collects(entry)) {
            throw new StateConflictException("This event is not collecting scrutineering checks");
        }
        ScrutineeringFlag existing = flags.findOpen(entryId, ScrutineeringFlagKind.RECHECK, null).orElse(null);
        if (existing != null) {
            return existing;
        }
        ScrutineeringFlag flag = new ScrutineeringFlag();
        flag.setEventId(entry.getEventId());
        flag.setEntryId(entryId);
        flag.setKind(ScrutineeringFlagKind.RECHECK);
        flag.setReason(clean(reason));
        flag.setRaisedBy(actor.userId());
        flag.setRaisedAt(clock.instant());
        ScrutineeringFlag saved = flags.save(flag);
        holds.holdGridRacesOf(entryId);
        audit.entry(actor, "SCRUTINEERING_FLAG_RAISED").entity("scrutineering_flag", saved.getId())
                .event(entry.getEventId()).summary("Flagged entry " + entryId + " for a recheck"
                        + (saved.getReason() == null ? "" : ": " + saved.getReason())).record();
        return saved;
    }

    /**
     * Confirms a failed post-race check: the entry's result in the race is voided. Open to a referee or the race
     * director, either of whom is enough. 409 unless the flag is a post-race flag that is still open.
     */
    public ScrutineeringFlag confirm(Actor actor, long flagId, String note) {
        ScrutineeringFlag flag = flags.getOrThrow(flagId);
        if (flag.getKind() != ScrutineeringFlagKind.POST_RACE || flag.getStatus() != ScrutineeringFlagStatus.OPEN) {
            throw new StateConflictException("Only an open post-race flag can be confirmed");
        }
        Race race = races.getOrThrow(flag.getRaceId());
        if (race.getStatus() != RaceStatus.FINISHED) {
            throw new StateConflictException("The race has not finished");
        }
        resolve(flag, ScrutineeringFlagStatus.CONFIRMED, actor, note);
        audit.entry(actor, "SCRUTINEERING_FLAG_CONFIRMED").entity("scrutineering_flag", flagId)
                .event(flag.getEventId()).race(flag.getRaceId())
                .summary("Confirmed the failed post-race check of entry " + flag.getEntryId()
                        + ": the result in race " + flag.getRaceId() + " is voided").record();
        publisher.publishEvent(new FinishedRaceCorrected(flag.getRaceId()));
        return flag;
    }

    /**
     * Dismisses a flag. A post-race flag, open or already confirmed, is not upheld (a confirmed one gives the
     * result back); an open recheck is withdrawn. 409 for a flag already cleared or dismissed.
     */
    public ScrutineeringFlag dismiss(Actor actor, long flagId, String note) {
        ScrutineeringFlag flag = flags.getOrThrow(flagId);
        boolean wasVoid = flag.getStatus() == ScrutineeringFlagStatus.CONFIRMED;
        if (flag.getStatus() != ScrutineeringFlagStatus.OPEN && !wasVoid) {
            throw new StateConflictException("That flag is already decided");
        }
        resolve(flag, ScrutineeringFlagStatus.DISMISSED, actor, note);
        audit.entry(actor, "SCRUTINEERING_FLAG_DISMISSED").entity("scrutineering_flag", flagId)
                .event(flag.getEventId()).summary("Dismissed the scrutineering flag on entry " + flag.getEntryId()
                        + (wasVoid ? ", giving the voided result back" : "")).record();
        afterDecision(flag, wasVoid);
        return flag;
    }

    /** A scrutineer clears a recheck once the car has been looked at again. 409 unless it is an open recheck. */
    public ScrutineeringFlag clear(Actor actor, long flagId, String note) {
        ScrutineeringFlag flag = flags.getOrThrow(flagId);
        if (flag.getKind() != ScrutineeringFlagKind.RECHECK || flag.getStatus() != ScrutineeringFlagStatus.OPEN) {
            throw new StateConflictException("Only an open recheck can be cleared");
        }
        resolve(flag, ScrutineeringFlagStatus.CLEARED, actor, note);
        audit.entry(actor, "SCRUTINEERING_FLAG_CLEARED").entity("scrutineering_flag", flagId)
                .event(flag.getEventId()).summary("Cleared the recheck of entry " + flag.getEntryId()).record();
        afterDecision(flag, false);
        return flag;
    }

    private void afterDecision(ScrutineeringFlag flag, boolean wasVoid) {
        if (flag.getKind() == ScrutineeringFlagKind.RECHECK) {
            holds.releaseGridRacesOf(flag.getEntryId());
        }
        if (wasVoid) {
            publisher.publishEvent(new FinishedRaceCorrected(flag.getRaceId()));
        }
    }

    private void resolve(ScrutineeringFlag flag, ScrutineeringFlagStatus status, Actor actor, String note) {
        flag.setStatus(status);
        flag.setResolvedBy(actor.userId());
        flag.setResolvedAt(clock.instant());
        flag.setResolutionNote(clean(note));
        flags.save(flag);
    }

    private static String clean(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String stripped = text.strip();
        return stripped.length() > 500 ? stripped.substring(0, 500) : stripped;
    }
}
