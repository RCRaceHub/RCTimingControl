package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.racecontrol.RaceControlService;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderItemDto;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lets a race director run a pending heat or final later (#838), for example after the decoder restarted and the
 * heat was restarted, so drivers can recharge their batteries. The race is put straight after a later pending race
 * the director picks; every race of the event then gets a {@code run_rank} (through {@link RunRanker}), so the new
 * order reads the same on race control, the boards and the pre-race check. Regenerating the rounds replaces the
 * races and so the ranks.
 *
 * <p>A heat keeps its own grid and car numbers, because those belong to the heat, and its results stay with it,
 * so nothing but the order changes. Moves that would break the order of results are refused: a race may not pass a
 * race of its own class that belongs to another round, or another final or leg of the class, and a Bump Up final
 * never moves, since each of those takes drivers from the final below. It may not leave its day plan span either,
 * since the span's time window is what the run order is laid out against.
 *
 * <p>Runs in one transaction with its audit row, on the caller's thread.
 */
@Service
@Transactional
public class HeatRunOrderService {

    private final RaceRepository raceRepository;
    private final RoundRepository roundRepository;
    private final EventClassRepository eventClassRepository;
    private final RaceFormatService raceFormatService;
    private final RunOrderQuery runOrderQuery;
    private final AuditService audit;
    private final AutoRunService autoRunService;
    private final RunRanker runRanker;
    private final RaceControlService raceControlService;

    public HeatRunOrderService(RaceRepository raceRepository,
                               RoundRepository roundRepository,
                               EventClassRepository eventClassRepository,
                               RaceFormatService raceFormatService,
                               RunOrderQuery runOrderQuery,
                               AuditService audit,
                               AutoRunService autoRunService,
                               RunRanker runRanker,
                               RaceControlService raceControlService) {
        this.raceRepository = raceRepository;
        this.roundRepository = roundRepository;
        this.eventClassRepository = eventClassRepository;
        this.raceFormatService = raceFormatService;
        this.runOrderQuery = runOrderQuery;
        this.audit = audit;
        this.autoRunService = autoRunService;
        this.runRanker = runRanker;
        this.raceControlService = raceControlService;
    }

    /**
     * Moves a pending race to run straight after another pending race that is later in the run order.
     *
     * @param afterRaceId  the race it should run after
     * @param restartFirst when true the race may be on the grid, running or stopped, and is restarted from scratch
     *                     (as {@link RaceControlService#restart}, audited) in the same transaction, after every
     *                     check has passed, so a refused move never discards a race's timing
     * @throws EntityNotFoundException if either race is not in the event's run order (HTTP 404)
     * @throws StateConflictException  (HTTP 409) if either race has been called or started, the target is not
     *                                 later in the order, the race belongs to a Bump Up class, the move would pass
     *                                 a race of the same class that must stay after it, or it would leave its
     *                                 day plan span
     */
    public void moveLater(Actor actor, Long raceId, Long afterRaceId, boolean restartFirst) {
        Race race = raceRepository.getOrThrow(raceId);
        Round round = roundRepository.getOrThrow(race.getRoundId());
        long eventId = round.getEventId();
        List<RunOrderItemDto> order = runOrderQuery.findForEvent(eventId);
        int at = indexOf(order, raceId);
        int to = indexOf(order, afterRaceId);
        if (to <= at) {
            throw new StateConflictException("A heat can only move later; pick a race after it in the run order");
        }
        RunOrderItemDto moving = order.get(at);
        RunOrderItemDto target = order.get(to);
        // The entities are read in this write transaction, so a grid call committed a moment ago is seen
        Race targetRace = raceRepository.getOrThrow(afterRaceId);
        requireMovable(moving, race.getStatus(), restartFirst);
        requirePending(target, targetRace.getStatus());
        boolean bumpUp = "FINAL".equals(moving.roundType()) && eventClassRepository.findById(moving.eventClassId())
                .map(raceFormatService::getEffectiveConfig).orElse(null) instanceof BumpUpConfig;
        if (bumpUp) {
            throw new StateConflictException(label(moving) + " is a bump-up final, which always runs in its set order");
        }
        Round targetRound = roundRepository.getOrThrow(targetRace.getRoundId());
        if (!Objects.equals(round.getDaySpanId(), targetRound.getDaySpanId())) {
            throw new StateConflictException(label(moving) + " can't move out of its part of the day plan");
        }
        for (RunOrderItemDto passed : order.subList(at + 1, to + 1)) {
            if (passed.eventClassId() == moving.eventClassId() && !sameRoundHeat(moving, passed)) {
                throw new StateConflictException(label(moving) + " can't run after " + label(passed)
                        + ", which has to stay after it");
            }
        }

        boolean restart = restartFirst && race.getStatus() != RaceStatus.PENDING;
        if (restart) {
            raceControlService.restart(actor, raceId);
        }
        List<Long> reordered = new ArrayList<>(order.stream().map(RunOrderItemDto::raceId).toList());
        reordered.remove(at);
        reordered.add(to, raceId);
        runRanker.rank(reordered);

        // Auto run may be counting down to the race that has just moved
        autoRunService.requestReplan(eventId);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("afterRaceId", afterRaceId);
        after.put("fromPlace", at + 1);
        after.put("toPlace", to + 1);
        after.put("restarted", restart);
        audit.entry(actor, "HEAT_MOVED_LATER").entity("race", raceId).race(raceId).event(eventId)
                .summary("Moved " + label(moving) + " later in the run order, to run after " + label(target))
                .after(after).record();
    }

    private static void requirePending(RunOrderItemDto item, RaceStatus status) {
        if (status != RaceStatus.PENDING) {
            throw new StateConflictException(label(item) + " has been called or started; restart it first to move it");
        }
    }

    /** The race to move must be pending, or with {@code restartFirst} anything but finished. */
    private static void requireMovable(RunOrderItemDto item, RaceStatus status, boolean restartFirst) {
        if (restartFirst && status != RaceStatus.FINISHED) {
            return;
        }
        requirePending(item, status);
    }

    /** Two heats of one qualifying or practice round may swap places; nothing else of the same class may. */
    private static boolean sameRoundHeat(RunOrderItemDto a, RunOrderItemDto b) {
        return a.finalLetter() == null && b.finalLetter() == null && a.roundNumber() == b.roundNumber()
                && a.roundType().equals(b.roundType());
    }

    private static int indexOf(List<RunOrderItemDto> order, Long raceId) {
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).raceId() == raceId) {
                return i;
            }
        }
        throw new EntityNotFoundException("Race " + raceId + " is not in this event's run order");
    }

    private static String label(RunOrderItemDto item) {
        if (item.finalLetter() == null) {
            return "Heat " + item.heatNumber() + " of " + item.className();
        }
        return "Final " + item.finalLetter() + " (" + item.className() + ")";
    }
}
