package dev.monkeypatch.rctiming.domain.result;

import dev.monkeypatch.rctiming.domain.round.FinalsMarshalPenalties;
import dev.monkeypatch.rctiming.domain.round.ShikabaneOrdering;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Clock;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringFlagRepository;
import dev.monkeypatch.rctiming.domain.race.LapSplit;
import dev.monkeypatch.rctiming.domain.race.LapSplitRepository;
import dev.monkeypatch.rctiming.domain.race.MarshalAdjustment;
import dev.monkeypatch.rctiming.domain.race.MarshalAdjustmentRepository;
import dev.monkeypatch.rctiming.domain.race.Penalty;
import dev.monkeypatch.rctiming.domain.race.PenaltyType;
import dev.monkeypatch.rctiming.domain.race.PenaltyRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceElimination;
import dev.monkeypatch.rctiming.domain.race.RaceEliminationRepository;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshot;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.persistence.AfterCommit;
import dev.monkeypatch.rctiming.timing.LapOrder;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import dev.monkeypatch.rctiming.resultsexport.FinishedRaceCorrected;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keeps the stored result of a race (the {@code ResultSnapshot}), the only record of a race's positions once it
 * is over. Live positions are held in memory by {@link LapTimingService} during the race and written here once, when
 * the race finishes; this is also where later corrections (penalties, marshal laps) are folded in.
 *
 * <p>Two versions of the result are kept: the one as timed, which never changes, and the corrected one that
 * championship points, exports and result screens read. Corrections are always applied to the timed one, so
 * applying them twice cannot double them. Everything here runs in the caller's write transaction, on a request
 * thread; the finish command calls {@link #snapshot} inside the same transaction as the state change.
 */
@Service
@Transactional
public class ResultSnapshotService {

    private static final Logger log = LoggerFactory.getLogger(ResultSnapshotService.class);

    private final Clock clock;
    private final RaceRepository raceRepository;
    private final RoundRepository roundRepository;
    private final LapTimingService lapTimingService;
    private final ResultSnapshotRepository resultSnapshotRepository;
    private final ResultSnapshotJson snapshotJson;
    private final RaceEntryRepository raceEntryRepository;
    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;
    private final PenaltyRepository penaltyRepository;
    private final MarshalAdjustmentRepository marshalAdjustmentRepository;
    private final FinalsMarshalPenalties finalsMarshalPenalties;
    private final RaceEliminationRepository raceEliminationRepository;
    private final LapSplitRepository lapSplitRepository;
    private final ScrutineeringFlagRepository scrutineeringFlags;

    @Autowired
    public ResultSnapshotService(RaceRepository raceRepository,
                                  RoundRepository roundRepository,
                                  LapTimingService lapTimingService,
                                  ResultSnapshotRepository resultSnapshotRepository,
                                  ResultSnapshotJson snapshotJson,
                                  RaceEntryRepository raceEntryRepository,
                                  EntryRepository entryRepository,
                                  CompetitorRepository competitorRepository,
                                  PenaltyRepository penaltyRepository,
                                  MarshalAdjustmentRepository marshalAdjustmentRepository,
                                  FinalsMarshalPenalties finalsMarshalPenalties,
                                  RaceEliminationRepository raceEliminationRepository,
                                  LapSplitRepository lapSplitRepository,
                                  ScrutineeringFlagRepository scrutineeringFlags) {
        this(raceRepository, roundRepository, lapTimingService, resultSnapshotRepository, snapshotJson, raceEntryRepository, entryRepository, competitorRepository, penaltyRepository, marshalAdjustmentRepository, finalsMarshalPenalties, raceEliminationRepository, lapSplitRepository, scrutineeringFlags, Clock.systemUTC());
    }

    /** For tests: the clock is injected so time can be fixed. */
    ResultSnapshotService(RaceRepository raceRepository,
                                  RoundRepository roundRepository,
                                  LapTimingService lapTimingService,
                                  ResultSnapshotRepository resultSnapshotRepository,
                                  ResultSnapshotJson snapshotJson,
                                  RaceEntryRepository raceEntryRepository,
                                  EntryRepository entryRepository,
                                  CompetitorRepository competitorRepository,
                                  PenaltyRepository penaltyRepository,
                                  MarshalAdjustmentRepository marshalAdjustmentRepository,
                                  FinalsMarshalPenalties finalsMarshalPenalties,
                                  RaceEliminationRepository raceEliminationRepository,
                                  LapSplitRepository lapSplitRepository,
                                  ScrutineeringFlagRepository scrutineeringFlags,
                           Clock clock) {
        this.clock = clock;
        this.raceRepository = raceRepository;
        this.roundRepository = roundRepository;
        this.lapTimingService = lapTimingService;
        this.resultSnapshotRepository = resultSnapshotRepository;
        this.snapshotJson = snapshotJson;
        this.raceEntryRepository = raceEntryRepository;
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.penaltyRepository = penaltyRepository;
        this.marshalAdjustmentRepository = marshalAdjustmentRepository;
        this.finalsMarshalPenalties = finalsMarshalPenalties;
        this.raceEliminationRepository = raceEliminationRepository;
        this.lapSplitRepository = lapSplitRepository;
        this.scrutineeringFlags = scrutineeringFlags;
    }

    /**
     * Persists the final race result snapshot on FINISHED transition.
     * Idempotent — upserts by raceId.
     *
     * <p>Stores the result as timed, and the result with time penalties applied (#63): lap penalties and
     * marshal lap adjustments given during the race are already in the timed laps.
     */
    public void snapshot(long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        Round round = roundRepository.findById(race.getRoundId()).orElse(null);

        List<ResultSnapshotDto.ResultRow> positions;
        List<ResultSnapshotDto.PositionAtLap> lapHistory;

        Optional<LiveRaceState> stateOpt = lapTimingService.peek(raceId);
        if (stateOpt.isPresent()) {
            LiveRaceState state = stateOpt.get();
            // As timed: time penalties are added once, by corrected()
            List<LiveTimingRowDto> rows = state.calculateTimedPositions();

            Map<Long, EntryInfo> entryInfo = resolveEntryInfo(raceId);

            positions = new ArrayList<>();
            long raceStartMs = 0L;
            if (race.getStartType() == StartType.ROLLING && state.firstCrossingMs() > 0) {
                // A rolling start's clock waits for the first car, so total times run from its first crossing
                raceStartMs = state.firstCrossingMs();
            } else if (race.getStartedAt() != null) {
                raceStartMs = race.getStartedAt().toEpochMilli();
            } else {
                log.warn("Race {} has no startedAt — totalTimeMs will be 0 for all positions", raceId);
            }
            for (LiveTimingRowDto row : rows) {
                EntryInfo info = entryInfo.getOrDefault(row.entryId(), EntryInfo.UNKNOWN);
                // A stagger start times each car from its own first crossing, which the live state works out
                long totalTimeMs = state.isStaggered()
                        ? Objects.requireNonNullElse(row.totalTimeMs(), 0L)
                        : (raceStartMs > 0 && row.lastPassingTimeMs() > raceStartMs)
                        ? row.lastPassingTimeMs() - raceStartMs : 0L;
                positions.add(new ResultSnapshotDto.ResultRow(
                        row.position(),
                        row.entryId(),
                        info.competitorId(),
                        info.driverName(),
                        info.carNumber(),
                        row.lapsCompleted(),
                        totalTimeMs,
                        row.bestLapMs(),
                        row.gapToLeaderMs()
                ).withDnf(state.isDnf(row.entryId(), clock.millis()) && !row.finished() && row.lapsCompleted() > 0));
            }

            lapHistory = buildLapHistory(rows, stateOpt.orElse(null));
        } else {
            log.info("Race {} finished with no in-memory state — storing empty snapshot", raceId);
            positions = List.of();
            lapHistory = List.of();
        }

        ResultSnapshot snapshot = resultSnapshotRepository.findByRaceId(raceId)
                .orElseGet(ResultSnapshot::new);
        snapshot.setRaceId(raceId);
        snapshot.setFinishedAt(race.getFinishedAt() != null ? race.getFinishedAt() : clock.instant());

        snapshot.setTimedPositionsJson(snapshotJson.write(raceId, positions));
        snapshot.setPositionsJson(snapshotJson.write(raceId, corrected(race, snapshot.getFinishedAt(), positions)));
        snapshot.setLapHistoryJson(snapshotJson.write(raceId, lapHistory));

        resultSnapshotRepository.save(snapshot);
        // Kept until the commit: if the finish rolls back, the race is running again and needs its timing
        AfterCommit.run(() -> lapTimingService.releaseState(raceId));
        log.info("Persisted result snapshot for race {}", raceId);
    }

    /**
     * Rebuilds a finished race's result after a correction (#63): a penalty, or a marshal lap adjustment
     * given after the finish. Runs in the correction's transaction, so the results export it requests is
     * built from the corrected result.
     */
    @EventListener
    @Order(1)
    public void onFinishedRaceCorrected(FinishedRaceCorrected event) {
        applyCorrections(event.raceId());
    }

    /**
     * Recalculates the stored result from the result as timed and every correction made so far. Does nothing but
     * log if the race has no snapshot (it has not finished).
     */
    public void applyCorrections(long raceId) {
        Optional<ResultSnapshot> found = resultSnapshotRepository.findByRaceId(raceId);
        if (found.isEmpty()) {
            log.warn("Race {} has no result snapshot to correct", raceId);
            return;
        }
        Race race = raceRepository.getOrThrow(raceId);
        ResultSnapshot snapshot = found.get();
        String timedJson = snapshot.getTimedPositionsJson() != null
                ? snapshot.getTimedPositionsJson() : snapshot.getPositionsJson();
        List<ResultSnapshotDto.ResultRow> timed = snapshotJson.positions(raceId, timedJson);
        snapshot.setTimedPositionsJson(timedJson);
        snapshot.setPositionsJson(snapshotJson.write(raceId, corrected(race, snapshot.getFinishedAt(), timed)));
        resultSnapshotRepository.save(snapshot);
        log.info("Recalculated the result of race {} after a correction", raceId);
    }

    /**
     * The timed result with corrections applied. Time penalties always add time here: live timing shows them during
     * the race, but the timed result it is built from leaves them out. Lap penalties and marshal lap adjustments
     * count only when given after the finish, since those given during the race changed the live laps the timed
     * result came from. Corrections from before the race last started belong to a run that was restarted, and are left out. A marshal penalty for the
     * finals takes its lap here whenever it was given, since nothing applies it during the race. Cars marked as not
     * started, by an official or automatically (see {@link #neverCrossedTheLine}), and cars whose result a referee or the
     * race director voided after a failed post-race check (see {@code ScrutineeringFlagService}), are put last with no laps once everything else is applied.
     */
    private List<ResultSnapshotDto.ResultRow> corrected(Race race, Instant finishedAt,
                                                        List<ResultSnapshotDto.ResultRow> timed) {
        Instant startedAt = race.getStartedAt();
        Map<Long, Integer> lapDeltas = new HashMap<>();
        Map<Long, Long> addedTimeMs = new HashMap<>();

        for (Penalty penalty : penaltyRepository.findByRaceId(race.getId())) {
            Instant at = penalty.getAppliedAt();
            if (at == null || (startedAt != null && at.isBefore(startedAt))) continue;
            if (penalty.getPenaltyType() == PenaltyType.TIME) {
                long ms = penalty.getValue().multiply(BigDecimal.valueOf(1000))
                        .setScale(0, RoundingMode.HALF_UP).longValueExact();
                addedTimeMs.merge(penalty.getEntryId(), ms, Long::sum);
            } else if (penalty.getPenaltyType() == PenaltyType.LAP && !at.isBefore(finishedAt)) {
                lapDeltas.merge(penalty.getEntryId(), -penalty.getValue().intValue(), Integer::sum);
            }
        }
        for (MarshalAdjustment adjustment : marshalAdjustmentRepository.findByRaceIdOrderByAdjustedAt(race.getId())) {
            Instant at = adjustment.getAdjustedAt();
            if (RaceStatus.FINISHED.name().equals(adjustment.getRaceStateAtTime())
                    && at != null && !at.isBefore(finishedAt)) {
                lapDeltas.merge(adjustment.getEntryId(), adjustment.getLapDelta(), Integer::sum);
            }
        }

        // A split lap (#956) adds one lap to the car and leaves its total time as it was
        for (LapSplit split : lapSplitRepository.findByRaceIdOrderBySplitAt(race.getId())) {
            lapDeltas.merge(split.getEntryId(), 1, Integer::sum);
        }

        // A marshal penalty for a final costs a lap in the driver's first final, whenever it was given
        finalsMarshalPenalties.lapsOffIn(race)
                .forEach((entryId, laps) -> lapDeltas.merge(entryId, -laps, Integer::sum));

        // Shikabane: the cars dead at the end, first to die first (empty for any other race)
        List<Long> dead = raceEliminationRepository.findByRaceId(race.getId()).stream()
                .filter(RaceElimination::isActive).map(RaceElimination::getEntryId).toList();

        // A marshal can credit laps to a car the decoder never saw, which has no row in the timed result,
        // and a car can die before it ever crossed the line
        List<ResultSnapshotDto.ResultRow> rows = new ArrayList<>(timed);
        Map<Long, EntryInfo> entryInfo = null;
        // Cars marked as not started, by an official or automatically, go last with no laps (see DnsOrdering)
        Set<Long> notStarted = raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId()).stream()
                .filter(RaceEntry::isDns).map(RaceEntry::getEntryId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        notStarted.addAll(neverCrossedTheLine(race, timed, new java.util.HashSet<>(dead), lapDeltas));
        // A result a referee or the race director voided after a failed post-race check (#1161) is shown as not run
        notStarted.addAll(scrutineeringFlags.findVoidedEntryIds(race.getId()));
        Set<Long> needsRow = new LinkedHashSet<>(dead);
        needsRow.addAll(notStarted);
        lapDeltas.forEach((entryId, delta) -> {
            if (delta > 0) needsRow.add(entryId);
        });
        for (long entryId : needsRow) {
            if (rows.stream().noneMatch(r -> r.entryId() == entryId)) {
                if (entryInfo == null) entryInfo = resolveEntryInfo(race.getId());
                EntryInfo info = entryInfo.getOrDefault(entryId, EntryInfo.UNKNOWN);
                rows.add(new ResultSnapshotDto.ResultRow(rows.size() + 1, entryId, info.competitorId(),
                        info.driverName(), info.carNumber(), 0, 0L, null, null));
            }
        }
        // A car marked as not started never ran, whatever the decoder or a marshal credited it: take its laps out
        // before ranking so it cannot lead and skew the other cars' gaps
        if (!notStarted.isEmpty()) {
            rows.replaceAll(r -> notStarted.contains(r.entryId())
                    ? new ResultSnapshotDto.ResultRow(r.position(), r.entryId(), r.competitorId(), r.driverName(),
                            r.carNumber(), 0, 0L, null, null).withDns(true)
                    : r);
            notStarted.forEach(lapDeltas::remove);
        }
        List<ResultSnapshotDto.ResultRow> ordered = ShikabaneOrdering.apply(
                ResultCorrections.apply(rows, lapDeltas, addedTimeMs, lapTimingService.sharedPlacesOnTies()), dead);
        return DnsOrdering.apply(ordered, notStarted);
    }

    /**
     * The cars of a qualifying heat that count as not started without an official marking them: on the grid, in the
     * race, never seen by the decoder (no row in the timed result), with no lap credited by a marshal and not
     * confirmed as having raced. A car that crossed the line at all keeps its row, so a car that started and broke
     * down after its first crossing is not one of these, though one that never reached the line at all is. Empty
     * for an abandoned heat, when no timed car completed a lap (a decoder that was off or lost says nothing about who
     * started), and for any round but qualifying: a final's grid holds drivers who bumped up to the final above and
     * never raced this one. An official can undo one ({@code DidNotStartService}).
     *
     * @param race      the heat
     * @param timed     the timed rows, which hold every car the decoder saw
     * @param dead      Shikabane cars eliminated, which are not DNS even with no passing
     * @param lapDeltas laps credited or taken off per entry; a car credited laps did start
     * @return the entry ids to treat as not started, in grid order
     */
    private Set<Long> neverCrossedTheLine(Race race, List<ResultSnapshotDto.ResultRow> timed, Set<Long> dead,
                                          Map<Long, Integer> lapDeltas) {
        // A heat that was abandoned, or where no car completed a lap, says nothing about who started
        if (race.getAbandonedAt() != null || timed.stream().noneMatch(r -> r.lapsCompleted() > 0)) {
            return Set.of();
        }
        Set<Long> seen = timed.stream().map(ResultSnapshotDto.ResultRow::entryId).collect(Collectors.toSet());
        List<RaceEntry> unseen = raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId()).stream()
                .filter(e -> !seen.contains(e.getEntryId()) && !e.isConfirmedStarted() && !e.isDns()
                        && !dead.contains(e.getEntryId()) && lapDeltas.getOrDefault(e.getEntryId(), 0) <= 0)
                .toList();
        if (unseen.isEmpty()
                || !roundRepository.findById(race.getRoundId()).map(r -> r.getType() == RoundType.QUALIFIER).orElse(false)) {
            return Set.of();
        }
        Set<Long> out = new LinkedHashSet<>();
        for (RaceEntry onGrid : unseen) {
            boolean withdrawn = entryRepository.findById(onGrid.getEntryId())
                    .map(e -> e.getStatus() == EntryStatus.WITHDRAWN).orElse(false);
            if (!withdrawn) {
                out.add(onGrid.getEntryId());
            }
        }
        return out;
    }

    /**
     * The entry ids of a finished race's stored result, best first: the corrected result, with a Shikabane race's
     * dead cars behind the survivors. Empty when the race has no stored result. Runs in the caller's transaction.
     */
    public List<Long> finishingOrder(long raceId) {
        return resultSnapshotRepository.findByRaceId(raceId)
                .map(s -> snapshotJson.positions(raceId, s.getPositionsJson()).stream()
                        .map(ResultSnapshotDto.ResultRow::entryId).toList())
                .orElse(List.of());
    }

    /** Removes the race's stored result, such as when the race is restarted to run again. A no-op if there is none. */
    public void deleteByRaceId(long raceId) {
        resultSnapshotRepository.findByRaceId(raceId)
                .ifPresent(resultSnapshotRepository::delete);
        log.info("Deleted result snapshot for race {}", raceId);
    }

    /** The driver and car number recorded against an entry in the result snapshot. */
    private record EntryInfo(Long competitorId, String driverName, String carNumber) {
        static final EntryInfo UNKNOWN = new EntryInfo(null, "Unknown", null);
    }

    private Map<Long, EntryInfo> resolveEntryInfo(long raceId) {
        List<RaceEntry> raceEntries = raceEntryRepository.findByRaceIdOrderByGridPosition(raceId);
        return raceEntries.stream()
                .collect(Collectors.toMap(
                        RaceEntry::getEntryId,
                        re -> {
                            Optional<Entry> entry = entryRepository.findById(re.getEntryId());
                            if (entry.isEmpty()) return EntryInfo.UNKNOWN;
                            Long competitorId = entry.get().getCompetitorId();
                            String name = Optional.ofNullable(competitorId)
                                    .flatMap(competitorRepository::findById)
                                    .map(Competitor::getDisplayName)
                                    .orElse("Unknown");
                            String carNum = re.getCarNumber() != null ? re.getCarNumber().toString() : null;
                            return new EntryInfo(competitorId, name, carNum);
                        },
                        (a, b) -> a  // keep first on duplicate real ID (defensive)
                ));
    }

    /**
     * Builds a lap history: for each lap, where each car stood when it completed that lap, with its lap time.
     * The places come from {@link LapOrder}, so a position chart shows who passed whom. The state parameter is
     * nullable: legacy snapshots or races without live state get the final position and a null lapTimeMs. Each car
     * with a grid position also gets a lap 0 entry (its grid place, no lap time) so the chart starts from the grid;
     * code reading lap times must skip lap 0.
     *
     * <p>A correction
     * after the race rebuilds this from the live state if it is still held, otherwise the stored history is kept.
     */
    private List<ResultSnapshotDto.PositionAtLap> buildLapHistory(List<LiveTimingRowDto> rows, LiveRaceState state) {
        List<ResultSnapshotDto.PositionAtLap> history = new ArrayList<>();
        LapOrder order = LapOrder.of(rows, state);
        for (LapOrder.Place start : order.startPlaces()) {
            history.add(new ResultSnapshotDto.PositionAtLap(0, start.entryId(), start.position(), null));
        }
        for (int lap = 1; lap <= order.leaderLaps(); lap++) {
            Map<Long, Integer> placeAtLap = order.placesAfterLap(lap);
            for (LiveTimingRowDto row : rows) {
                if (row.lapsCompleted() >= lap) {
                    history.add(new ResultSnapshotDto.PositionAtLap(lap, row.entryId(),
                            placeAtLap.getOrDefault(row.entryId(), row.position()), order.lapTimeMs(row.entryId(), lap)));
                }
            }
        }
        return history;
    }
}
