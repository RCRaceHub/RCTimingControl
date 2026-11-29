package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.racecontrol.FinalLegsDto;
import dev.monkeypatch.rctiming.query.racecontrol.FinalsRoundsDto;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Works out the combined result of each class that runs its finals in rounds (#865), from the results stored when
 * each final finished. {@link FinalsPlacing} places the class within a round and {@link FinalLegScoring} adds the
 * rounds up. A round counts once all its finals have finished and none was abandoned. It only reads; race control,
 * the boards and the championship standings call it on their request threads.
 */
@Service
public class FinalsRoundsService {

    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;
    private final EventClassRepository eventClassRepository;
    private final RacingClassRepository racingClassRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final ResultSnapshotRepository resultSnapshotRepository;
    private final ResultSnapshotJson snapshotJson;
    private final RaceFormatService raceFormatService;
    private final PublicNames publicNames;

    public FinalsRoundsService(EntryRepository entryRepository,
                               CompetitorRepository competitorRepository,
                               EventClassRepository eventClassRepository,
                               RacingClassRepository racingClassRepository,
                               RaceRepository raceRepository,
                               RaceEntryRepository raceEntryRepository,
                               ResultSnapshotRepository resultSnapshotRepository,
                               ResultSnapshotJson snapshotJson,
                               RaceFormatService raceFormatService,
                               PublicNames publicNames) {
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.eventClassRepository = eventClassRepository;
        this.racingClassRepository = racingClassRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.resultSnapshotRepository = resultSnapshotRepository;
        this.snapshotJson = snapshotJson;
        this.raceFormatService = raceFormatService;
        this.publicNames = publicNames;
    }

    /** One result per class of the event that runs its finals in rounds, with the full names, for officials. */
    @ReadTransaction
    public List<FinalsRoundsDto> forEvent(Long eventId) {
        return all(eventId, null);
    }

    /** The same results for the public boards, each name shown as the competitor allows (#265). */
    @ReadTransaction
    public List<FinalsRoundsDto> forEventPublic(Long eventId) {
        return all(eventId, publicNames.snapshot());
    }

    /** The class's combined result with the full names; empty unless it runs its finals in rounds. */
    @ReadTransaction
    public Optional<FinalsRoundsDto> forEventClass(Long eventClassId) {
        return eventClassRepository.findById(eventClassId).flatMap(c -> combine(c, null));
    }

    private List<FinalsRoundsDto> all(Long eventId, PublicNames.Snapshot restricted) {
        return eventClassRepository.findByEventId(eventId).stream()
                .flatMap(c -> combine(c, restricted).stream())
                .toList();
    }

    private Optional<FinalsRoundsDto> combine(EventClass eventClass, PublicNames.Snapshot restricted) {
        Map<Integer, List<Race>> byRound = new TreeMap<>();
        raceRepository.findByEventClassIdAndRoundType(eventClass.getId(), RoundType.FINAL).stream()
                .filter(r -> r.getFinalsRound() != null)
                .sorted(Comparator.comparing(Race::getFinalLetter))
                .forEach(r -> byRound.computeIfAbsent(r.getFinalsRound(), k -> new ArrayList<>()).add(r));
        if (byRound.isEmpty()) {
            return Optional.empty();
        }
        Set<Long> drivers = new LinkedHashSet<>();
        Map<Long, ResultSnapshotDto.ResultRow> sample = new HashMap<>();
        List<Integer> scoredRounds = new ArrayList<>();
        List<Map<Long, FinalLegScoring.Placed>> scored = new ArrayList<>();
        boolean complete = true;
        for (Map.Entry<Integer, List<Race>> round : byRound.entrySet()) {
            Map<Race, Set<Long>> grids = new LinkedHashMap<>();
            for (Race race : round.getValue()) {
                Set<Long> grid = new LinkedHashSet<>();
                raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId())
                        .stream().map(RaceEntry::getEntryId).forEach(grid::add);
                // A final nobody is on (kept only for its records) is never run, so it holds nothing up
                if (!grid.isEmpty()) {
                    grids.put(race, grid);
                    // Everyone on a grid of any round is in the class's finals, so they score for a round they missed
                    drivers.addAll(grid);
                }
            }
            Set<Race> finals = grids.keySet();
            boolean finished = !finals.isEmpty()
                    && finals.stream().allMatch(r -> r.getStatus() == RaceStatus.FINISHED);
            complete &= finished;
            boolean counts = finished && finals.stream().noneMatch(r -> r.getAbandonedAt() != null);
            List<FinalsPlacing.Final> results = new ArrayList<>();
            if (!counts) {
                continue;
            }
            for (Race race : finals) {
                List<ResultSnapshotDto.ResultRow> rows = resultSnapshotRepository.findByRaceId(race.getId())
                        .map(snapshot -> snapshotJson.positions(race.getId(), snapshot.getPositionsJson()))
                        .orElse(List.of());
                results.add(new FinalsPlacing.Final(race.getId(), race.getFinalLetter(), rows, grids.get(race)));
            }
            Map<Long, Map<Long, Integer>> places = FinalsPlacing.places(results, null);
            Map<Long, FinalLegScoring.Placed> inRound = new LinkedHashMap<>();
            for (FinalsPlacing.Final result : results) {
                Map<Long, FinalLegScoring.Run> runs = new HashMap<>();
                for (ResultSnapshotDto.ResultRow row : result.positions()) {
                    runs.put(row.entryId(), new FinalLegScoring.Run(row.lapsCompleted(), row.totalTimeMs()));
                    sample.putIfAbsent(row.entryId(), row);
                    drivers.add(row.entryId());
                }
                places.get(result.raceId()).forEach((entryId, place) -> inRound.put(entryId,
                        new FinalLegScoring.Placed(place, runs.getOrDefault(entryId, FinalLegScoring.Run.NONE))));
            }
            scoredRounds.add(round.getKey());
            scored.add(inRound);
        }
        int roundsCounted = raceFormatService.finalsRoundsCounted(eventClass);
        List<FinalLegsDto.Row> rows = new ArrayList<>();
        if (!scored.isEmpty()) {
            for (FinalLegScoring.Standing s : FinalLegScoring.rankPlaced(scored, drivers, roundsCounted)) {
                ResultSnapshotDto.ResultRow row = sample.get(s.entryId());
                // A driver with no result row in a scored round is still named from their entry
                Competitor competitor = row != null ? null : entryRepository.findById(s.entryId())
                        .flatMap(e -> competitorRepository.findById(e.getCompetitorId())).orElse(null);
                Long competitorId = row != null ? row.competitorId() : competitor == null ? null : competitor.getId();
                String name = row != null ? row.driverName()
                        : competitor == null ? "Entry " + s.entryId() : competitor.getDisplayName();
                String car = row == null ? null : row.carNumber();
                rows.add(new FinalLegsDto.Row(rows.size() + 1, s.entryId(), competitorId,
                        restricted == null ? name : restricted.of(competitorId, name, car), car,
                        s.points(), s.laps(), s.timeMs(), s.legPoints(), s.counted()));
            }
        }
        String className = racingClassRepository.findById(eventClass.getRacingClassId())
                .map(RacingClass::getName).orElse("Class " + eventClass.getRacingClassId());
        return Optional.of(new FinalsRoundsDto(eventClass.getId(), className, byRound.size(), roundsCounted,
                List.copyOf(scoredRounds), complete, rows));
    }
}
