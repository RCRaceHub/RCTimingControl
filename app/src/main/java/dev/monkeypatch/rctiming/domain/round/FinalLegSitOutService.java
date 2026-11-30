package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.result.ResultSnapshotService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The triple A main's sit-out rule (ROAR 14.3.7 and 8.8.6, #945): a driver who wins the first two legs of the A final
 * does not run the third and scores the did-not-run points. It is a setting of the race scoring system
 * ({@code doubleWinnerSitsOut}), copied onto the format like the other scoring options.
 *
 * <p>{@code RaceStateMachineService} calls {@link #applyAfterLeg} on the timing/request thread inside the finish
 * transaction, after the leg's result is stored. The driver's row is removed from leg 3's grid; scoring needs no
 * change, because {@link FinalLegScoring} gives a driver on leg 1's grid who has no run in a leg the did-not-run
 * points. Nothing is done once leg 3 has been called, so a late correction cannot pull a car off a grid that is
 * already on track.
 */
@Service
@Transactional
public class FinalLegSitOutService {

    /** The leg that the winner of the first two legs sits out. */
    private static final int SIT_OUT_LEG = 3;

    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final RoundRepository roundRepository;
    private final EventClassRepository eventClassRepository;
    private final RaceFormatService raceFormatService;
    private final ResultSnapshotService resultSnapshotService;
    private final AuditService audit;

    public FinalLegSitOutService(RaceRepository raceRepository, RaceEntryRepository raceEntryRepository,
                                 RoundRepository roundRepository, EventClassRepository eventClassRepository,
                                 RaceFormatService raceFormatService, ResultSnapshotService resultSnapshotService,
                                 AuditService audit) {
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.roundRepository = roundRepository;
        this.eventClassRepository = eventClassRepository;
        this.raceFormatService = raceFormatService;
        this.resultSnapshotService = resultSnapshotService;
        this.audit = audit;
    }

    /**
     * Takes the winner of legs 1 and 2 off leg 3's grid when {@code finished} is leg 2 of an A final whose format asks
     * for it. Does nothing for any other race, when leg 3 has been called, when either leg has no stored result (such
     * as an abandoned leg), or when the two legs had different winners.
     *
     * @param finished the race that has just finished, with its result stored
     * @return the entry that sits out, or empty when nobody does
     */
    public Optional<Long> applyAfterLeg(Race finished) {
        // ROAR's rule is for the A main only, whatever the event's legs scope
        if (!"A".equals(finished.getFinalLetter()) || finished.getHeatNumber() != 2 || finished.getFinalsRound() != null) {
            return Optional.empty();
        }
        EventClass eventClass = eventClassRepository.findById(finished.getEventClassId()).orElse(null);
        if (eventClass == null || !raceFormatService.doubleWinnerSitsOut(eventClass)) {
            return Optional.empty();
        }
        List<Race> legs = raceRepository.findByRoundIdOrderBySequenceInRound(finished.getRoundId()).stream()
                .filter(r -> Objects.equals(r.getFinalLetter(), finished.getFinalLetter()))
                .filter(r -> Objects.equals(r.getEventClassId(), finished.getEventClassId()))
                .toList();
        Race first = leg(legs, 1);
        Race third = leg(legs, SIT_OUT_LEG);
        if (first == null || third == null || third.getStatus() != RaceStatus.PENDING
                || first.getStatus() != RaceStatus.FINISHED || first.getAbandonedAt() != null) {
            return Optional.empty();
        }
        Long firstWinner = winner(first);
        Long secondWinner = winner(finished);
        if (firstWinner == null || !firstWinner.equals(secondWinner)) {
            return Optional.empty();
        }
        List<RaceEntry> onThird = raceEntryRepository.findByRaceIdOrderByGridPosition(third.getId()).stream()
                .filter(e -> firstWinner.equals(e.getEntryId())).toList();
        if (onThird.isEmpty()) {
            return Optional.empty();
        }
        raceEntryRepository.deleteAll(onThird);
        Long eventId = roundRepository.findById(third.getRoundId()).map(Round::getEventId).orElse(null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("entryId", firstWinner);
        after.put("wonLegRaceIds", List.of(first.getId(), finished.getId()));
        audit.entry(Actor.system("leg-sit-out"), "A_FINAL_LEG_SIT_OUT").entity("race", third.getId())
                .race(third.getId()).event(eventId)
                .summary("Took entry " + firstWinner + " off leg " + SIT_OUT_LEG + " of the " + third.getFinalLetter()
                        + " final: they won the first two legs")
                .after(after).record();
        return Optional.of(firstWinner);
    }

    private static Race leg(List<Race> legs, int heatNumber) {
        return legs.stream().filter(r -> r.getHeatNumber() == heatNumber).findFirst().orElse(null);
    }

    /** The winner of a finished leg from its stored result, or null when it has none. */
    private Long winner(Race leg) {
        if (leg.getAbandonedAt() != null) {
            return null;
        }
        List<Long> order = resultSnapshotService.finishingOrder(leg.getId());
        return order.isEmpty() ? null : order.get(0);
    }
}
