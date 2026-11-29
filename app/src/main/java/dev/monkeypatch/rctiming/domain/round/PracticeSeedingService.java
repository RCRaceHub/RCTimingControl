package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.PracticeRanking;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Seeded practice seeds qualifying (#875): once the event's practice has finished, re-deals the qualifying heats that
 * have not been called yet, fastest practice lap first, so the quickest drivers in practice are spread across the heats
 * by the same snake draw the heats were first made with. Race control starts it with a button (Dave's choice), so
 * nothing changes on its own.
 *
 * <p>A driver's practice time is the event's practice ranking ({@link PracticeRanking}: fastest lap, or the quickest 2 or 3
 * laps in a row) taken over each finished practice heat's lap times, the best across heats. Drivers with no
 * practice lap keep their old relative order after those with one. Each qualifying round is dealt separately but by the
 * same ranking, so a class's rounds keep one line-up, and the round that had grid positions keeps having them. A
 * class's heats in a round keep their number and their place in the run order; only who is in them changes, by moving
 * the existing race entries. Runs in one write transaction, on the request thread. Needs the experimental day planner
 * switch.
 */
@Service
@Transactional
public class PracticeSeedingService {

    private final ExperimentalSettingsService experimental;
    private final EventRepository eventRepository;
    private final RoundRepository roundRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final ResultSnapshotRepository snapshotRepository;
    private final ResultSnapshotJson snapshotJson;
    private final AuditService audit;

    public PracticeSeedingService(ExperimentalSettingsService experimental, EventRepository eventRepository,
                                  RoundRepository roundRepository, RaceRepository raceRepository,
                                  RaceEntryRepository raceEntryRepository, ResultSnapshotRepository snapshotRepository,
                                  ResultSnapshotJson snapshotJson, AuditService audit) {
        this.experimental = experimental;
        this.eventRepository = eventRepository;
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotJson = snapshotJson;
        this.audit = audit;
    }

    /**
     * Re-deals the event's qualifying heats by practice result and records {@code QUALIFYING_SEEDED_FROM_PRACTICE}.
     *
     * @return how many drivers were placed
     * @throws StateConflictException (HTTP 409) when the planner switch is off, the event has no practice or no
     *                                qualifying, a practice heat has not finished, or a qualifying heat has been called
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such event
     */
    public int seedQualifyingFromPractice(Actor actor, Long eventId) {
        if (!experimental.get().dayPlanner()) {
            throw new StateConflictException("The day planner is switched off. An admin turns it on under "
                    + "Experimental features");
        }
        Event event = eventRepository.getOrThrow(eventId);
        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        List<Round> practice = rounds.stream().filter(r -> r.getType() == RoundType.PRACTICE).toList();
        List<Round> qualifying = rounds.stream().filter(r -> r.getType() == RoundType.QUALIFIER).toList();
        if (practice.isEmpty()) {
            throw new StateConflictException("This event has no practice to seed qualifying from");
        }
        if (qualifying.isEmpty()) {
            throw new StateConflictException("This event has no qualifying heats to seed");
        }
        // The event's practice ranking (fastest lap, or best 2 or 3 laps in a row) decides what counts as quickest
        PracticeRanking ranking = event.getPracticeRanking();
        Map<Long, Long> bestLapByEntry = new HashMap<>();
        for (Round round : practice) {
            for (Race race : raceRepository.findByRoundIdOrderBySequenceInRound(round.getId())) {
                if (race.getStatus() != RaceStatus.FINISHED) {
                    throw new StateConflictException("Practice has not finished yet, so qualifying cannot be "
                            + "seeded from it");
                }
                snapshotRepository.findByRaceId(race.getId()).ifPresent(snapshot -> {
                    Map<Long, List<ResultSnapshotDto.PositionAtLap>> lapsByEntry = new HashMap<>();
                    for (ResultSnapshotDto.PositionAtLap lap : snapshotJson.lapHistory(race.getId(),
                            snapshot.getLapHistoryJson())) {
                        if (lap.lapNumber() > 0) {
                            lapsByEntry.computeIfAbsent(lap.entryId(), k -> new ArrayList<>()).add(lap);
                        }
                    }
                    lapsByEntry.forEach((entryId, laps) -> {
                        laps.sort(Comparator.comparingInt(ResultSnapshotDto.PositionAtLap::lapNumber));
                        Long best = ranking.best(laps.stream().map(ResultSnapshotDto.PositionAtLap::lapTimeMs).toList());
                        if (best != null && best > 0) {
                            bestLapByEntry.merge(entryId, best, Math::min);
                        }
                    });
                });
            }
        }
        int placed = 0;
        for (Round round : qualifying) {
            List<Race> races = raceRepository.findByRoundIdOrderBySequenceInRound(round.getId());
            for (Race race : races) {
                if (race.getStatus() != RaceStatus.PENDING) {
                    throw new StateConflictException("A qualifying heat has already been called or started, so "
                            + "qualifying can no longer be seeded from practice");
                }
            }
            // A class's heats are dealt among themselves: a mixed group's heats are recorded against its first class
            Map<Long, List<Race>> heatsByClass = new LinkedHashMap<>();
            for (Race race : races) {
                heatsByClass.computeIfAbsent(race.getEventClassId(), k -> new ArrayList<>()).add(race);
            }
            for (List<Race> heats : heatsByClass.values()) {
                placed += redeal(heats, bestLapByEntry);
            }
        }
        audit.entry(actor, "QUALIFYING_SEEDED_FROM_PRACTICE").entity("event", event.getId()).event(event.getId())
                .summary("Seeded the qualifying heats of " + event.getName() + " from practice: " + placed
                        + " driver places in " + qualifying.size() + " rounds")
                .record();
        return placed;
    }

    /** Moves the race entries of {@code heats} so the fastest practice laps are spread by a snake draw. */
    private int redeal(List<Race> heats, Map<Long, Long> bestLapByEntry) {
        List<RaceEntry> current = new ArrayList<>();
        for (Race heat : heats) {
            current.addAll(raceEntryRepository.findByRaceIdOrderByGridPosition(heat.getId()));
        }
        if (current.isEmpty()) {
            return 0;
        }
        boolean hadGrid = current.stream().anyMatch(e -> e.getGridPosition() != null);
        // Stable: drivers with no practice lap, or an equal one, keep their old order
        List<RaceEntry> ranked = new ArrayList<>(current);
        ranked.sort(Comparator.comparingLong(e -> bestLapByEntry.getOrDefault(e.getEntryId(), Long.MAX_VALUE)));
        int heatCount = heats.size();
        List<List<RaceEntry>> dealt = new ArrayList<>();
        for (int h = 0; h < heatCount; h++) {
            dealt.add(new ArrayList<>());
        }
        for (int i = 0; i < ranked.size(); i++) {
            int pass = i / heatCount;
            int offset = i % heatCount;
            dealt.get(pass % 2 == 0 ? offset : heatCount - 1 - offset).add(ranked.get(i));
        }
        for (int h = 0; h < heatCount; h++) {
            List<RaceEntry> inHeat = dealt.get(h);
            for (int pos = 0; pos < inHeat.size(); pos++) {
                RaceEntry entry = inHeat.get(pos);
                entry.setRaceId(heats.get(h).getId());
                entry.setGridPosition(hadGrid ? pos + 1 : null);
                entry.setCarNumber(pos + 1);
                raceEntryRepository.save(entry);
            }
        }
        return ranked.size();
    }
}
