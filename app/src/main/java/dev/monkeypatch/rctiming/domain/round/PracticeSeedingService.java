package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpan;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Seeded practice seeds qualifying (#875): once the event's practice has been run, re-deals the qualifying heats that
 * have not been called yet, quickest practice driver first, so the fastest are spread across the heats by the same
 * snake draw the heats were first made with ({@link RoundGeneratorService#snakeHeat}). Race control starts it with a
 * button, so nothing changes on its own.
 *
 * <p>Only practice from a seeded practice span counts: a timed practice span ({@code seedsQualifying} false) runs
 * heats whose results are kept but not used here.
 *
 * <p>A driver's practice time is the event's practice ranking ({@link PracticeRanking}: fastest lap, or the quickest
 * 2 or 3 laps in a row) taken over each finished practice heat's lap times, the best across heats. Practice heats that
 * were never run, or were abandoned, give no times. Drivers with no practice time keep their place in the old seeding:
 * the old order is rebuilt from the heats by undoing the snake, and the ranked drivers are placed ahead of them, so
 * pressing the button twice, or for a class nobody practised, changes nothing. Only qualifying rounds whose heats are
 * all still waiting are dealt; a round that has finished is left alone, and one that is part way through refuses the
 * whole request. Withdrawn drivers are left where they are and not dealt. A class's heats in a round keep their number
 * and place in the run order; only who is in them changes, by moving the existing race entries, and each moved driver
 * takes the car number of the new place (and the grid place, in the round that had grid places).
 *
 * <p>Runs on the request thread in one write transaction.
 */
@Service
@Transactional
public class PracticeSeedingService {

    private final EventRepository eventRepository;
    private final RoundRepository roundRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final EntryRepository entryRepository;
    private final ResultSnapshotRepository snapshotRepository;
    private final ResultSnapshotJson snapshotJson;
    private final AuditService audit;
    private final DaySpanRepository daySpans;

    public PracticeSeedingService(EventRepository eventRepository,
                                  RoundRepository roundRepository, RaceRepository raceRepository,
                                  RaceEntryRepository raceEntryRepository, EntryRepository entryRepository,
                                  ResultSnapshotRepository snapshotRepository, ResultSnapshotJson snapshotJson,
                                  AuditService audit, DaySpanRepository daySpans) {
        this.eventRepository = eventRepository;
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.entryRepository = entryRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotJson = snapshotJson;
        this.audit = audit;
        this.daySpans = daySpans;
    }

    /** What seeding did: driver places dealt in qualifying heats, and how many of those had no practice time. */
    public record Seeded(int drivers, int withoutTime) {}

    /**
     * Re-deals the event's waiting qualifying heats by practice result and records
     * {@code QUALIFYING_SEEDED_FROM_PRACTICE}.
     *
     * @throws StateConflictException (HTTP 409) when the event has no practice or no
     *                                qualifying, a practice heat is on the grid or running, no practice lap time
     *                                exists, a qualifying round is part way through, or none is left waiting
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (HTTP 404) when there is no such event
     */
    public Seeded seedQualifyingFromPractice(Actor actor, Long eventId) {
        Event event = eventRepository.getOrThrow(eventId);
        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        List<Round> practice = rounds.stream().filter(r -> r.getType() == RoundType.PRACTICE && seeds(r)).toList();
        List<Round> qualifying = rounds.stream().filter(r -> r.getType() == RoundType.QUALIFIER).toList();
        if (practice.isEmpty()) {
            throw new StateConflictException("This event has no seeded practice to seed qualifying from; "
                    + "timed practice does not count");
        }
        if (qualifying.isEmpty()) {
            throw new StateConflictException("This event has no qualifying heats to seed");
        }
        Map<Long, Long> bestByEntry = practiceTimes(practice, event.getPracticeRanking());
        if (bestByEntry.isEmpty()) {
            throw new StateConflictException("No practice lap times are stored yet, so there is nothing to seed "
                    + "qualifying from");
        }
        int placed = 0;
        int withoutTime = 0;
        int seededRounds = 0;
        for (Round round : qualifying) {
            List<Race> races = raceRepository.findByRoundIdOrderBySequenceInRound(round.getId());
            boolean allWaiting = races.stream().allMatch(r -> r.getStatus() == RaceStatus.PENDING);
            boolean allDone = races.stream().allMatch(r -> r.getStatus() == RaceStatus.FINISHED);
            if (allDone) {
                continue;
            }
            if (!allWaiting) {
                throw new StateConflictException("A qualifying heat has already been called or started, so "
                        + "qualifying can no longer be seeded from practice");
            }
            seededRounds++;
            // A class's heats are dealt among themselves: a mixed group's heats are recorded against its first class
            Map<Long, List<Race>> heatsByClass = new LinkedHashMap<>();
            for (Race race : races) {
                heatsByClass.computeIfAbsent(race.getEventClassId(), k -> new ArrayList<>()).add(race);
            }
            for (List<Race> heats : heatsByClass.values()) {
                int[] counts = redeal(heats, bestByEntry);
                placed += counts[0];
                withoutTime += counts[1];
            }
        }
        if (seededRounds == 0) {
            throw new StateConflictException("Every qualifying heat has already been run, so there is nothing left "
                    + "to seed");
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("drivers", placed);
        after.put("withoutPracticeTime", withoutTime);
        after.put("rounds", seededRounds);
        after.put("practiceRanking", event.getPracticeRanking().name());
        audit.entry(actor, "QUALIFYING_SEEDED_FROM_PRACTICE").entity("event", event.getId()).event(event.getId())
                .summary("Seeded the qualifying heats of " + event.getName() + " from practice: " + placed
                        + " driver places in " + seededRounds + " rounds, " + withoutTime + " with no practice time")
                .after(after).record();
        return new Seeded(placed, withoutTime);
    }

    /** False for a practice round made by a timed practice span, whose results do not seed qualifying. */
    private boolean seeds(Round round) {
        return round.getDaySpanId() == null
                || daySpans.findById(round.getDaySpanId()).map(DaySpan::isSeedsQualifying).orElse(true);
    }

    /**
     * Each driver's quickest practice time under {@code ranking} across the finished practice heats, in
     * milliseconds. Practice heats that were never run give nothing.
     *
     * @throws StateConflictException (HTTP 409) when a practice heat is on the grid, running or stopped
     */
    private Map<Long, Long> practiceTimes(List<Round> practice, PracticeRanking ranking) {
        Map<Long, Long> bestByEntry = new HashMap<>();
        for (Round round : practice) {
            for (Race race : raceRepository.findByRoundIdOrderBySequenceInRound(round.getId())) {
                if (race.getStatus() == RaceStatus.GRID || race.getStatus() == RaceStatus.RUNNING
                        || race.getStatus() == RaceStatus.STOPPED) {
                    throw new StateConflictException("A practice heat is still on the grid or running, so qualifying "
                            + "cannot be seeded from practice yet");
                }
                if (race.getStatus() != RaceStatus.FINISHED) {
                    continue;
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
                            bestByEntry.merge(entryId, best, Math::min);
                        }
                    });
                });
            }
        }
        return bestByEntry;
    }

    /**
     * Moves the race entries of {@code heats} (one class's heats of a round, in heat order) so the quickest practice
     * times are spread by the snake draft. Runs inside the caller's write transaction.
     *
     * <p>Locked drivers and everyone in a locked heat (#1119) stay where they are: they are not dealt, a locked heat is
     * dealt into by nobody, and the others take the grid places the locked drivers leave free.
     *
     * @return {@code [drivers dealt, drivers with no practice time]}; a class nobody practised is left as it is
     */
    /** The index in {@code heats} of the heat the row is in now. */
    private static int heatOf(List<Race> heats, RaceEntry row) {
        for (int h = 0; h < heats.size(); h++) {
            if (heats.get(h).getId().equals(row.getRaceId())) {
                return h;
            }
        }
        throw new IllegalStateException("Race entry " + row.getId() + " is in none of the class's heats");
    }

    private int[] redeal(List<Race> heats, Map<Long, Long> bestByEntry) {
        int heatCount = heats.size();
        boolean hadGrid = false;
        Map<RaceEntry, Integer> seedOf = new HashMap<>();
        // A locked driver, or anyone in a locked heat (#1119), is not dealt: they stay on their place
        Map<Integer, Set<Integer>> keptPlaces = new HashMap<>();
        for (int h = 0; h < heatCount; h++) {
            List<RaceEntry> inHeat = new ArrayList<>(raceEntryRepository.findByRaceIdOrderByGridPosition(heats.get(h).getId()));
            inHeat.sort(Comparator.comparing(RaceEntry::getCarNumber, Comparator.nullsLast(Comparator.naturalOrder())));
            for (int pos = 0; pos < inHeat.size(); pos++) {
                RaceEntry re = inHeat.get(pos);
                hadGrid |= re.getGridPosition() != null;
                if (heats.get(h).isLocked() || re.isLocked()) {
                    keptPlaces.computeIfAbsent(h, k -> new HashSet<>())
                            .add(re.getGridPosition() != null ? re.getGridPosition() : re.getCarNumber());
                    continue;
                }
                Entry entry = entryRepository.findById(re.getEntryId()).orElse(null);
                if (entry == null || entry.getStatus() != EntryStatus.CONFIRMED) {
                    // a withdrawn driver stays where they are and is not dealt; their place is not given away
                    keptPlaces.computeIfAbsent(h, k -> new HashSet<>())
                            .add(re.getGridPosition() != null ? re.getGridPosition() : re.getCarNumber());
                    continue;
                }
                // The place in the old seeding this row came from, by undoing the snake
                int seed = pos * heatCount + (pos % 2 == 0 ? h : heatCount - 1 - h);
                seedOf.put(re, seed);
            }
        }
        List<Integer> open = new ArrayList<>();
        for (int h = 0; h < heatCount; h++) {
            if (!heats.get(h).isLocked()) {
                open.add(h);
            }
        }
        List<RaceEntry> ranked = new ArrayList<>(seedOf.keySet());
        ranked.sort(Comparator.comparingInt(seedOf::get));
        // Stable, so drivers with no time (or an equal one) stay in their old seeding order
        ranked.sort(Comparator.comparingLong(e -> bestByEntry.getOrDefault(e.getEntryId(), Long.MAX_VALUE)));
        int withoutTime = (int) ranked.stream().filter(e -> !bestByEntry.containsKey(e.getEntryId())).count();
        if (open.isEmpty() || ranked.size() == withoutTime) {
            return new int[] {0, 0};
        }
        List<List<RaceEntry>> dealt = new ArrayList<>();
        for (int h = 0; h < heatCount; h++) {
            dealt.add(new ArrayList<>());
        }
        // Each open heat keeps the number of dealt drivers it had, so locks do not change the heat sizes
        int[] room = new int[heatCount];
        for (RaceEntry entry : ranked) {
            room[heatOf(heats, entry)]++;
        }
        int slot = 0;
        for (RaceEntry entry : ranked) {
            int h = open.get(RoundGeneratorService.snakeHeat(slot, open.size()));
            while (dealt.get(h).size() >= room[h]) {
                h = open.get(RoundGeneratorService.snakeHeat(++slot, open.size()));
            }
            dealt.get(h).add(entry);
            slot++;
        }
        for (int h = 0; h < heatCount; h++) {
            List<RaceEntry> inHeat = dealt.get(h);
            Set<Integer> taken = keptPlaces.getOrDefault(h, Set.of());
            int place = 0;
            for (RaceEntry entry : inHeat) {
                do {
                    place++;
                } while (taken.contains(place));
                entry.setRaceId(heats.get(h).getId());
                entry.setGridPosition(hadGrid ? place : null);
                entry.setCarNumber(place);
                raceEntryRepository.save(entry);
            }
        }
        return new int[] {ranked.size(), withoutTime};
    }
}
