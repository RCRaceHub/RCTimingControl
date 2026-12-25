package dev.monkeypatch.rctiming.domain.result;

import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.championship.ChampionshipStandingsQuery;
import dev.monkeypatch.rctiming.query.racecontrol.QualifyingTableDto;
import dev.monkeypatch.rctiming.domain.result.QualifyingStandingsService.QualifyingResult;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Builds each class's overall qualifying table from {@link QualifyingStandingsService}, so officials see the
 * order the finals are (or will be) seeded from, with driver names, and the public page shows the same table
 * with names as each competitor allows.
 */
@Service
@ReadTransaction
public class QualifyingTableService {

    private final EventClassRepository eventClassRepository;
    private final RacingClassRepository racingClassRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;
    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;
    private final QualifyingStandingsService qualifyingStandingsService;
    private final PublicNames publicNames;
    private final ChampionshipStandingsQuery championshipStandings;

    public QualifyingTableService(EventClassRepository eventClassRepository,
                                  RacingClassRepository racingClassRepository,
                                  RaceRepository raceRepository,
                                  RaceEntryRepository raceEntryRepository,
                                  EntryRepository entryRepository,
                                  CompetitorRepository competitorRepository,
                                  QualifyingStandingsService qualifyingStandingsService,
                                  PublicNames publicNames,
                                  ChampionshipStandingsQuery championshipStandings) {
        this.eventClassRepository = eventClassRepository;
        this.racingClassRepository = racingClassRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.qualifyingStandingsService = qualifyingStandingsService;
        this.publicNames = publicNames;
        this.championshipStandings = championshipStandings;
    }

    /** One table per class of the event that has qualifying heats, with full driver names for officials. */
    public List<QualifyingTableDto> forEvent(Long eventId) {
        return tables(eventId, false);
    }

    /** The same tables for the public, each name shown as the competitor allows (#265). */
    @ReadTransaction
    public List<QualifyingTableDto> forEventPublic(Long eventId) {
        return tables(eventId, true);
    }

    private List<QualifyingTableDto> tables(Long eventId, boolean forPublic) {
        PublicNames.Snapshot restricted = forPublic ? this.publicNames.snapshot() : null;
        List<QualifyingTableDto> tables = new ArrayList<>();
        Map<Long, Map<Long, Integer>> championshipPoints = null;
        for (EventClass eventClass : eventClassRepository.findByEventId(eventId)) {
            List<Race> heats = raceRepository.findByEventClassIdAndRoundType(eventClass.getId(), RoundType.QUALIFIER);
            if (heats.isEmpty()) {
                continue;
            }
            List<Race> finals = raceRepository.findByEventClassIdAndRoundType(eventClass.getId(), RoundType.FINAL);
            String className = racingClassRepository.findById(eventClass.getRacingClassId())
                    .map(RacingClass::getName).orElse("Class " + eventClass.getRacingClassId());
            Map<Long, String> carNumbers = carNumbers(heats);
            // A class with finals shows its championship points on the finals; one without scores from this table.
            // Both reads share this call's connection or snapshot, so the points agree with the table.
            Map<Long, Integer> classPoints = Map.of();
            if (finals.isEmpty()) {
                if (championshipPoints == null) {
                    championshipPoints = championshipStandings.qualifyingPointsFor(eventId);
                }
                classPoints = championshipPoints.getOrDefault(eventClass.getRacingClassId(), Map.of());
            }
            List<QualifyingTableDto.Row> rows = new ArrayList<>();
            int position = 1;
            Integer previousHeat = null;
            // The overall order is kept for run orders and top qualifier; only this table groups it by heat
            List<QualifyingResult> ranked = new ArrayList<>(
                    qualifyingStandingsService.rankedResultsFor(eventClass.getId()));
            ranked.sort(Comparator.comparingInt(r -> r.heat() == null ? 0 : r.heat()));
            for (QualifyingResult result : ranked) {
                // Heats that are separate overall races each count their positions from 1
                if (!Objects.equals(previousHeat, result.heat())) {
                    position = 1;
                    previousHeat = result.heat();
                }
                rows.add(new QualifyingTableDto.Row(position++, result.entryId(),
                        driverName(result.entryId(), restricted), carNumbers.get(result.entryId()),
                        result.lapsCompleted(), result.hasBestLap() ? result.bestLapMs() : null, result.points(),
                        result.rounds().stream()
                                .map(r -> new QualifyingTableDto.RoundPlace(r.place(), r.counted())).toList(),
                        result.heat(), classPoints.get(result.entryId()), result.runMs()));
            }
            QualifyingStandingsService.Basis basis = qualifyingStandingsService.basisOf(eventClass.getId());
            boolean byPoints = ranked.stream().anyMatch(r -> r.points() != null);
            String rankedBy = byPoints ? "POINTS" : switch (basis.type()) {
                case FASTEST_LAP -> "FASTEST_LAP";
                case CONSECUTIVE_LAPS -> "CONSECUTIVE_LAPS";
                default -> "TOTAL_LAPS";
            };
            tables.add(new QualifyingTableDto(eventClass.getId(), className,
                    (int) heats.stream().filter(h -> h.getStatus() == RaceStatus.FINISHED).count(), heats.size(),
                    finals.stream().anyMatch(f -> f.getStatus() != RaceStatus.PENDING), rows, rankedBy,
                    "CONSECUTIVE_LAPS".equals(rankedBy) ? basis.consecutiveLaps() : null));
        }
        return tables;
    }

    /** Each entry's car number in the given heats, by entry id; the number from the heat read last wins. */
    private Map<Long, String> carNumbers(List<Race> heats) {
        Map<Long, String> carNumbers = new HashMap<>();
        for (Race heat : heats) {
            for (RaceEntry raceEntry : raceEntryRepository.findByRaceIdOrderByGridPosition(heat.getId())) {
                if (raceEntry.getCarNumber() != null) {
                    carNumbers.put(raceEntry.getEntryId(), raceEntry.getCarNumber().toString());
                }
            }
        }
        return carNumbers;
    }

    /** The driver's name; with a snapshot, as the public may see it (the entry id tells hidden drivers apart). */
    private String driverName(Long entryId, PublicNames.Snapshot restricted) {
        return entryRepository.findById(entryId)
                .flatMap(e -> competitorRepository.findById(e.getCompetitorId()))
                .map(c -> restricted == null
                        ? c.getDisplayName()
                        : restricted.of(c.getId(), c.getDisplayName(), entryId))
                .orElse("Entry " + entryId);
    }
}
