package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.race.MarshalAdjustmentRepository;
import dev.monkeypatch.rctiming.domain.race.PenaltyRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceLabel;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStateMachineService;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.racecontrol.PreRaceReadinessDto;
import dev.monkeypatch.rctiming.query.racecontrol.PreRaceReadinessQuery;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import dev.monkeypatch.rctiming.timing.WarmUpCheckService;
import dev.monkeypatch.rctiming.timing.dto.JumpStartDto;
import dev.monkeypatch.rctiming.timing.dto.WrongHeatDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What race control does to one race, for {@code RaceControlController} and its neighbours: the lifecycle
 * commands, skipping to another race, and the pre-race readiness and jump start reads.
 *
 * <p>Each lifecycle command is one call of {@link RaceStateMachineService} and the audit row that records it, in one
 * write transaction, so the row exists only if the change committed (#139). Called on the request thread. The
 * state machine broadcasts the new state once the transaction commits. The reads run on the read pool.
 */
@Service
@Transactional
public class RaceControlService {

    private final RaceRepository raceRepository;
    private final RoundRepository roundRepository;
    private final EventClassRepository eventClassRepository;
    private final ResultSnapshotRepository resultSnapshotRepository;
    private final RaceStateMachineService stateMachine;
    private final AuditService audit;
    private final LapTimingService lapTimingService;
    private final RaceFormatService raceFormatService;
    private final WarmUpCheckService warmUpCheckService;
    private final PreRaceReadinessQuery preRaceReadinessQuery;
    private final RaceEntryRepository raceEntryRepository;
    private final MarshalAdjustmentRepository marshalAdjustmentRepository;
    private final PenaltyRepository penaltyRepository;
    private final LiveTimingHub hub;

    public RaceControlService(RaceRepository raceRepository,
                              RoundRepository roundRepository,
                              EventClassRepository eventClassRepository,
                              ResultSnapshotRepository resultSnapshotRepository,
                              RaceStateMachineService stateMachine,
                              AuditService audit,
                              LapTimingService lapTimingService,
                              RaceFormatService raceFormatService,
                              WarmUpCheckService warmUpCheckService,
                              PreRaceReadinessQuery preRaceReadinessQuery,
                              RaceEntryRepository raceEntryRepository,
                              MarshalAdjustmentRepository marshalAdjustmentRepository,
                              PenaltyRepository penaltyRepository,
                              LiveTimingHub hub) {
        this.raceRepository = raceRepository;
        this.roundRepository = roundRepository;
        this.eventClassRepository = eventClassRepository;
        this.resultSnapshotRepository = resultSnapshotRepository;
        this.stateMachine = stateMachine;
        this.audit = audit;
        this.lapTimingService = lapTimingService;
        this.raceFormatService = raceFormatService;
        this.warmUpCheckService = warmUpCheckService;
        this.preRaceReadinessQuery = preRaceReadinessQuery;
        this.raceEntryRepository = raceEntryRepository;
        this.marshalAdjustmentRepository = marshalAdjustmentRepository;
        this.penaltyRepository = penaltyRepository;
        this.hub = hub;
    }

    /**
     * Calls the grid: PENDING to GRID.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     * @throws dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException from any other state (HTTP 409)
     */
    public void callGrid(Actor actor, long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        RaceStatus before = race.getStatus();
        stateMachine.callGrid(race);
        recordLifecycle(actor, race, "RACE_GRID_CALLED", "Called the grid for", before);
    }

    /**
     * Starts the race, or resumes it when it was stopped; audited as {@code RACE_STARTED} or {@code RACE_RESUMED}.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     * @throws dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException from any state but GRID and
     *         STOPPED (HTTP 409)
     */
    public void start(Actor actor, long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        RaceStatus before = race.getStatus();
        stateMachine.start(race);
        // A start from STOPPED is a resume: say so, since the clock carries on
        recordLifecycle(actor, race, before == RaceStatus.STOPPED ? "RACE_RESUMED" : "RACE_STARTED",
                before == RaceStatus.STOPPED ? "Resumed" : "Started", before);
    }

    /**
     * Stops a running race (a red flag): RUNNING to STOPPED.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     * @throws dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException from any other state (HTTP 409)
     */
    public void stop(Actor actor, long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        RaceStatus before = race.getStatus();
        stateMachine.stop(race);
        recordLifecycle(actor, race, "RACE_STOPPED", "Stopped", before);
    }

    /**
     * Resets the race to PENDING from any state, FINISHED included. It clears the race's times and throws away its
     * result snapshot, live timing, marshal laps and penalties, so what is lost is written to the audit row first.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     */
    public void restart(Actor actor, long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        // Restart throws away the result, the marshal laps and penalties and the live timing, so what is lost is written down first
        Map<String, Object> lost = whatARestartDiscards(race);
        stateMachine.restart(race);
        audit.entry(actor, "RACE_RESTARTED")
                .entity("race", race.getId()).race(race.getId()).event(eventIdOf(race))
                .summary("Restarted " + describe(race) + ", discarding its timing, result, marshal laps and penalties")
                .before(lost).after(Map.of("status", RaceStatus.PENDING))
                .record();
    }

    /**
     * Finishes the race: RUNNING or STOPPED to FINISHED.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     * @throws dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException from any other state (HTTP 409)
     */
    public void finish(Actor actor, long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        RaceStatus before = race.getStatus();
        stateMachine.finish(race);
        recordLifecycle(actor, race, "RACE_FINISHED", "Finished", before);
    }

    /**
     * Finishes the race and marks it abandoned, keeping the laps so far.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     * @throws dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException once it is FINISHED (HTTP 409)
     */
    public void abandon(Actor actor, long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        RaceStatus before = race.getStatus();
        stateMachine.abandon(race);
        recordLifecycle(actor, race, "RACE_ABANDONED", "Abandoned", before);
    }

    /**
     * Abandons every race of a day plan span that has not yet been called to the grid, to cut a span short or drop
     * it (#882). Races on the grid, running or stopped are left to the director, and finished ones keep their
     * results. Each abandon is audited as usual, with one more row for the skip itself. Auto run sees the finishes
     * and moves on, holding first if the span waits for confirmation.
     *
     * @return how many races were abandoned
     * @throws StateConflictException (HTTP 409) when the span has nothing left to skip (or is not part of the event),
     *         or a race of another span is on the grid or running, since only the span the day is in can be skipped
     */
    public int skipSpan(Actor actor, long eventId, long spanId) {
        List<Race> pending = raceRepository.findPendingByDaySpan(eventId, spanId);
        if (pending.isEmpty()) {
            throw new StateConflictException("This part of the day has no races left to skip");
        }
        if (raceRepository.existsActiveOutsideDaySpan(eventId, spanId)) {
            throw new StateConflictException("A race of another part of the day is on the grid or running; "
                    + "only the part of the day that is under way can be skipped");
        }
        for (Race race : pending) {
            abandon(actor, race.getId());
        }
        audit.entry(actor, "DAY_SPAN_SKIPPED").entity("event", eventId).event(eventId)
                .summary("Skipped " + pending.size() + " unstarted races of a day plan span").record();
        return pending.size();
    }

    /**
     * Checks the target race is in the same event as the source race. Changes nothing.
     *
     * @return the event id both races belong to
     * @throws EntityNotFoundException  if either race does not exist (HTTP 404)
     * @throws IllegalArgumentException if the target is in a different event (HTTP 400)
     */
    @ReadTransaction
    public long skipTo(long raceId, long targetRaceId) {
        Race sourceRace = raceRepository.getOrThrow(raceId);
        // Named apart from the race in the path, so a bad target in the body is clear
        Race targetRace = raceRepository.findById(targetRaceId)
                .orElseThrow(() -> new EntityNotFoundException("Target race not found: " + targetRaceId));

        // Both races must belong to the same event (via their rounds)
        long sourceEventId = eventIdOf(sourceRace);
        if (sourceEventId != eventIdOf(targetRace)) {
            throw new IllegalArgumentException("Target race " + targetRaceId + " belongs to a different event");
        }
        return sourceEventId;
    }

    /**
     * Asks the streaming overlay to show a lower third for one car of the race (#533). Changes no data, so nothing is
     * audited; the overlay hides it again on its own. Runs on the request thread and broadcasts at once.
     *
     * @throws EntityNotFoundException if there is no such race, or the entry is not in it (HTTP 404)
     */
    @ReadTransaction
    public void featureDriver(long raceId, long entryId) {
        raceRepository.requireExists(raceId);
        raceEntryRepository.findByRaceIdAndEntryId(raceId, entryId)
                .orElseThrow(() -> new EntityNotFoundException("Entry " + entryId + " is not in race " + raceId));
        hub.broadcastFeaturedDriver(raceId, entryId);
    }

    /**
     * The grid call list and marshal duty list for a race, with how it starts (the race's own start type, or the
     * format's when it has none saved), the stagger interval and the entries the decoder has seen on the warm-up lap.
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     */
    @ReadTransaction
    public PreRaceReadinessDto preRaceReadiness(long raceId) {
        PreRaceReadinessDto readiness = preRaceReadinessQuery.load(raceId);
        Race race = raceRepository.getOrThrow(raceId);
        EventClass eventClass = eventClassRepository.findById(race.getEventClassId()).orElse(null);
        // A race made before it kept its start type takes the format's start, as the round generator would
        StartType startType = race.getStartType() != null ? race.getStartType()
                : raceFormatService.startType(eventClass, roundRepository.getOrThrow(race.getRoundId()).getType());
        return readiness.withStart(startType.name(), raceFormatService.staggerIntervalSeconds(eventClass))
                .withSeen(warmUpCheckService.seenEntryIds(raceId));
    }

    /**
     * The jump starts so far, in the order they happened; empty when none, or when the race is not in progress
     * (they are kept in memory with the race's live timing).
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     */
    @ReadTransaction
    public List<JumpStartDto> jumpStarts(long raceId) {
        raceRepository.requireExists(raceId);
        return lapTimingService.jumpStartsOf(raceId);
    }

    /**
     * The drivers whose transponders were seen in this race although they are in another heat, with what has been
     * decided on each; empty when none, or when the race is not in progress (kept in memory with the live timing).
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     */
    @ReadTransaction
    public List<WrongHeatDto> wrongHeats(long raceId) {
        raceRepository.requireExists(raceId);
        return lapTimingService.wrongHeatsOf(raceId);
    }

    /** Writes the audit row for a state change, in the transaction of the change. */
    private void recordLifecycle(Actor actor, Race race, String action, String verb, RaceStatus before) {
        audit.entry(actor, action)
                .entity("race", race.getId()).race(race.getId()).event(eventIdOf(race))
                .summary(verb + " " + describe(race))
                .before(before).after(race.getStatus())
                .record();
    }

    /**
     * What a restart takes away: the race's times, its stored result, its marshal laps and penalties, and the timing
     * held in memory.
     */
    private Map<String, Object> whatARestartDiscards(Race race) {
        Map<String, Object> lost = new LinkedHashMap<>();
        lost.put("status", race.getStatus());
        lost.put("startedAt", race.getStartedAt());
        lost.put("finishedAt", race.getFinishedAt());
        lost.put("abandonedAt", race.getAbandonedAt());
        resultSnapshotRepository.findByRaceId(race.getId()).ifPresent(snapshot -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", snapshot.getId());
            result.put("finishedAt", snapshot.getFinishedAt());
            result.put("positions", snapshot.getPositionsJson());
            lost.put("resultSnapshot", result);
        });
        List<Map<String, Object>> marshalLaps = new ArrayList<>();
        marshalAdjustmentRepository.findByRaceIdOrderByAdjustedAt(race.getId()).forEach(m -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("entryId", m.getEntryId());
            row.put("lapDelta", m.getLapDelta());
            row.put("by", m.getActingUserName());
            row.put("at", m.getAdjustedAt());
            marshalLaps.add(row);
        });
        lost.put("marshalLaps", marshalLaps);
        List<Map<String, Object>> penalties = new ArrayList<>();
        penaltyRepository.findByRaceId(race.getId()).forEach(p -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("entryId", p.getEntryId());
            row.put("type", p.getPenaltyType());
            row.put("value", p.getValue());
            row.put("reason", p.getReason());
            row.put("appliedBy", p.getAppliedBy());
            penalties.add(row);
        });
        lost.put("penalties", penalties);
        lapTimingService.peek(race.getId()).ifPresent(state -> lost.put("livePositions", state.calculatePositions()));
        return lost;
    }

    /** The race as an official knows it, such as {@code A final (race 42)} or {@code heat 2 (race 42)}. */
    private static String describe(Race race) {
        String what = race.getFinalLetter() != null
                ? ("Z".equals(race.getFinalLetter()) ? "zombie round"
                        : race.getFinalLetter() + " final" + RaceLabel.finalsRoundSuffix(race.getFinalsRound()))
                : "heat " + race.getHeatNumber();
        return what + " (race " + race.getId() + ")";
    }

    private long eventIdOf(Race race) {
        Round round = roundRepository.getOrThrow(race.getRoundId());
        return round.getEventId();
    }
}
