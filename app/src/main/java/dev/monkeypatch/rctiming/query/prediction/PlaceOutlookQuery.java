package dev.monkeypatch.rctiming.query.prediction;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.result.QualifyingStandingsService;
import dev.monkeypatch.rctiming.domain.result.QualifyingStandingsService.QualifyingResult;
import dev.monkeypatch.rctiming.domain.round.AutoFinalsSeedingService;
import dev.monkeypatch.rctiming.domain.round.AutoFinalsSeedingService.FinalsShape;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.championship.ChampionshipProjection;
import dev.monkeypatch.rctiming.query.championship.ChampionshipStandingsQuery;
import dev.monkeypatch.rctiming.query.championship.ChampionshipStandingsQuery.ProjectionBasis;
import dev.monkeypatch.rctiming.query.championship.StandingsRanking;
import dev.monkeypatch.rctiming.query.championship.StandingsRowDto;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.OptionalInt;
import java.util.stream.Collectors;

/**
 * The read side of the place predictions (#553): for an event class ranked by low points, where each driver is
 * heading while qualifying runs. It gathers the class's current order and round places, the rounds still to run and
 * the finals layout, and hands them to the pure {@link PlacePredictor}. Called by race control's Outlook panel
 * (officials only) on the request thread; runs in one read snapshot. Nothing is stored.
 */
@Service
@ReadTransaction
public class PlaceOutlookQuery {

    private final QualifyingStandingsService qualifyingStandings;
    private final AutoFinalsSeedingService finalsSeeding;
    private final EventClassRepository eventClassRepository;
    private final RaceRepository raceRepository;
    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;
    private final ExperimentalSettingsService experiments;
    private final ChampionshipStandingsQuery championships;

    public PlaceOutlookQuery(QualifyingStandingsService qualifyingStandings,
                             AutoFinalsSeedingService finalsSeeding,
                             EventClassRepository eventClassRepository,
                             RaceRepository raceRepository,
                             EntryRepository entryRepository,
                             CompetitorRepository competitorRepository,
                             ExperimentalSettingsService experiments,
                             ChampionshipStandingsQuery championships) {
        this.qualifyingStandings = qualifyingStandings;
        this.finalsSeeding = finalsSeeding;
        this.eventClassRepository = eventClassRepository;
        this.raceRepository = raceRepository;
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.experiments = experiments;
        this.championships = championships;
    }

    /**
     * The outlook of one event class.
     *
     * <p>Behind the {@code placeOutlook} experiment switch: answers unavailable while it is off.
     *
     * @throws EntityNotFoundException (404) for an unknown event class
     */
    public PlaceOutlook outlookFor(Long eventClassId) {
        EventClass eventClass = eventClassRepository.findById(eventClassId)
                .orElseThrow(() -> new EntityNotFoundException("Event class not found: " + eventClassId));
        if (!experiments.isOn("placeOutlook")) {
            return PlaceOutlook.unavailable();
        }
        OptionalInt bestX = qualifyingStandings.bestRoundsFor(eventClassId);
        if (bestX.isEmpty()) {
            return PlaceOutlook.unavailable();
        }
        List<QualifyingResult> ranked = qualifyingStandings.rankedResultsFor(eventClassId);
        if (ranked.isEmpty() || ranked.get(0).points() == null) {
            return PlaceOutlook.unavailable();
        }
        int totalRounds = (int) raceRepository.findByEventClassIdAndRoundType(eventClassId, RoundType.QUALIFIER)
                .stream().map(Race::getRoundId).distinct().count();
        int scored = ranked.stream().mapToInt(r -> r.rounds().size()).max().orElse(0);
        int roundsToRun = Math.max(0, totalRounds - scored);

        List<PlacePredictor.Driver> drivers = ranked.stream()
                .map(r -> new PlacePredictor.Driver(r.entryId(),
                        r.rounds().stream().map(QualifyingStandingsService.RoundPlace::place).toList()))
                .toList();
        Optional<FinalsShape> shape = finalsSeeding.finalsShape(eventClass, ranked.size());
        FinalsPlan plan = shape.map(s -> FinalsPlan.of(ranked.size(), s.finalsCount(), s.carsPerFinal(),
                s.bumpCount(), s.fillTopFirst())).orElse(null);

        Map<Long, String> names = ranked.stream()
                .collect(Collectors.toMap(QualifyingResult::entryId, r -> name(r.entryId()), (a, b) -> a));
        List<PlacePredictor.Prediction> predictions =
                PlacePredictor.predict(drivers, roundsToRun, bestX.getAsInt(), plan);
        Map<Long, ChampionshipProjection.Needs> needs = new HashMap<>();
        Map<Long, Integer> championshipNow = new HashMap<>();
        PlaceOutlook.Championship championship = null;
        Map<Long, Long> competitorOf = new HashMap<>();
        for (QualifyingResult r : ranked) {
            entryRepository.findById(r.entryId()).ifPresent(e -> competitorOf.put(r.entryId(), e.getCompetitorId()));
        }
        Optional<ProjectionBasis> basis = eventClass.getRacingClassId() == null ? Optional.empty()
                : championships.projectionBasisFor(eventClass.getEventId(), eventClass.getRacingClassId());
        if (basis.isPresent()) {
            ProjectionBasis b = basis.get();
            championship = new PlaceOutlook.Championship(b.championshipName());
            List<StandingsRowDto> before = new ArrayList<>(b.before());
            Set<Long> inTable = new HashSet<>();
            before.forEach(row -> inTable.add(row.driverId()));
            Map<Long, Integer> places = new HashMap<>();
            for (PlacePredictor.Prediction p : predictions) {
                Long driverId = competitorOf.get(p.entryId());
                if (driverId == null) {
                    continue;
                }
                // A competitor with two entries in the class is taken at their better place
                places.merge(driverId, p.rank(), Math::min);
                // A driver with no points yet is in the table at the bottom, as the real standings seed them
                if (inTable.add(driverId)) {
                    before.add(new StandingsRowDto(driverId, names.get(p.entryId()), eventClass.getRacingClassId(),
                            0, 0, List.of()));
                }
            }
            before = StandingsRanking.rank(before);
            before.forEach(row -> championshipNow.put(row.driverId(), row.position()));
            ChampionshipProjection.needs(before, b.bestX(), b.pointsScale(), b.roundNumber(), eventClass.getEventId(),
                    b.eventName(), places, ranked.size()).forEach(n -> needs.put(n.driverId(), n));
        }
        PlaceOutlook.Championship championshipInfo = championship;
        List<PlaceOutlook.Driver> out = predictions.stream().map(p -> {
            Long driverId = competitorOf.get(p.entryId());
            ChampionshipProjection.Needs n = driverId == null ? null : needs.get(driverId);
            List<PlaceOutlook.Need> list = new ArrayList<>();
            if (n != null) {
                for (int target = 1; target <= n.projectedPosition(); target++) {
                    list.add(new PlaceOutlook.Need(target, n.worstPlaceFor(target)));
                }
            }
            return new PlaceOutlook.Driver(p.entryId(), names.get(p.entryId()), p.rank(), p.bestRank(),
                    p.worstRank(), p.projectedFinal(), p.bestFinal(), p.worstFinal(), p.locked(), p.canBump(),
                    driverId == null ? null : championshipNow.get(driverId),
                    n == null ? null : n.projectedPosition(), list);
        }).toList();
        return new PlaceOutlook(true, roundsToRun, plan != null, out, championshipInfo);
    }

    private String name(Long entryId) {
        return entryRepository.findById(entryId)
                .flatMap(e -> competitorRepository.findById(e.getCompetitorId()))
                .map(c -> c.getDisplayName())
                .orElse("Driver");
    }
}
