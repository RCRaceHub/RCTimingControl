package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.domain.race.LapSplit;
import dev.monkeypatch.rctiming.domain.race.LapSplitRepository;
import dev.monkeypatch.rctiming.domain.race.MarshalAdjustment;
import dev.monkeypatch.rctiming.domain.race.MarshalAdjustmentRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.racecontrol.LapSplitSuggester;
import dev.monkeypatch.rctiming.domain.racecontrol.LapSplitSuggester.Suggestion;
import dev.monkeypatch.rctiming.domain.racecontrol.LapSplitSuggester.TimedLap;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the lap review of a finished heat (#956): each car's laps from the stored lap history, with the laps the
 * decoder probably missed flagged ({@link LapSplitSuggester}) and the splits already made applied. Read on a request
 * thread from the read pool, so it sees only committed splits.
 */
@Service
@ReadTransaction
public class LapReviewQuery {

    private final ResultSnapshotQuery resultSnapshotQuery;
    private final LapSplitRepository lapSplitRepository;
    private final MarshalAdjustmentRepository marshalAdjustmentRepository;
    private final RaceRepository raceRepository;
    private final RoundRepository roundRepository;

    public LapReviewQuery(ResultSnapshotQuery resultSnapshotQuery, LapSplitRepository lapSplitRepository,
                          MarshalAdjustmentRepository marshalAdjustmentRepository, RaceRepository raceRepository,
                          RoundRepository roundRepository) {
        this.resultSnapshotQuery = resultSnapshotQuery;
        this.lapSplitRepository = lapSplitRepository;
        this.marshalAdjustmentRepository = marshalAdjustmentRepository;
        this.raceRepository = raceRepository;
        this.roundRepository = roundRepository;
    }

    /**
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException 404 if the heat has no stored result
     */
    public LapReview load(long raceId) {
        ResultSnapshotDto result = resultSnapshotQuery.load(raceId);
        boolean locked = roundRepository.isLockedByLaterRound(raceRepository.getOrThrow(raceId).getRoundId());
        // Laps a marshal added or took off after the finish: a split for the same missed crossing would count twice
        Map<Long, Integer> marshalLaps = new HashMap<>();
        for (MarshalAdjustment adjustment : marshalAdjustmentRepository.findByRaceIdOrderByAdjustedAt(raceId)) {
            if (RaceStatus.FINISHED.name().equals(adjustment.getRaceStateAtTime())) {
                marshalLaps.merge(adjustment.getEntryId(), adjustment.getLapDelta(), Integer::sum);
            }
        }

        Map<Long, List<TimedLap>> timed = new LinkedHashMap<>();
        result.lapHistory().stream()
                .filter(l -> l.lapTimeMs() != null && l.lapNumber() >= 1)
                .sorted(Comparator.comparingInt(ResultSnapshotDto.PositionAtLap::lapNumber))
                .forEach(l -> timed.computeIfAbsent(l.entryId(), k -> new ArrayList<>())
                        .add(new TimedLap(l.lapNumber(), l.lapTimeMs())));
        Map<Long, Map<Integer, Suggestion>> suggestions = LapSplitSuggester.suggest(timed);
        Map<Long, Map<Integer, LapSplitSuggester.ShortLap>> shortLaps = LapSplitSuggester.suggestShort(timed);

        Map<Long, Map<Integer, LapSplit>> splits = new HashMap<>();
        for (LapSplit split : lapSplitRepository.findByRaceIdOrderBySplitAt(raceId)) {
            splits.computeIfAbsent(split.getEntryId(), k -> new HashMap<>()).put(split.getLapNumber(), split);
        }

        int candidates = 0;
        int shorts = 0;
        List<LapReview.Car> cars = new ArrayList<>();
        for (ResultSnapshotDto.ResultRow row : result.positions()) {
            List<TimedLap> laps = timed.getOrDefault(row.entryId(), List.of());
            if (laps.isEmpty()) {
                continue;
            }
            List<LapReview.Lap> lines = new ArrayList<>();
            int number = 0;
            for (TimedLap lap : laps) {
                LapSplit split = splits.getOrDefault(row.entryId(), Map.of()).get(lap.lapNumber());
                if (split != null) {
                    lines.add(new LapReview.Lap(++number, lap.lapNumber(), split.getFirstPartMs(), true, 1,
                            false, null, null, false, false, null));
                    lines.add(new LapReview.Lap(++number, lap.lapNumber(), lap.timeMs() - split.getFirstPartMs(),
                            true, 2, false, null, null, false, false, null));
                    continue;
                }
                Suggestion suggestion = suggestions.getOrDefault(row.entryId(), Map.of()).get(lap.lapNumber());
                if (suggestion != null) {
                    candidates++;
                }
                LapSplitSuggester.ShortLap shortLap = shortLaps.getOrDefault(row.entryId(), Map.of()).get(lap.lapNumber());
                Map<Integer, LapSplit> carSplits = splits.getOrDefault(row.entryId(), Map.of());
                // A car a marshal has already taken a lap off, or whose lap or next lap was split, is not flagged
                // again, so the correction can't be repeated (#1037)
                if (shortLap != null && (marshalLaps.getOrDefault(row.entryId(), 0) != 0
                        || carSplits.containsKey(lap.lapNumber()) || carSplits.containsKey(lap.lapNumber() + 1))) {
                    shortLap = null;
                }
                if (shortLap != null) {
                    shorts++;
                }
                lines.add(new LapReview.Lap(++number, lap.lapNumber(), lap.timeMs(), false, 0, suggestion != null,
                        suggestion == null ? null : suggestion.firstPartMs(),
                        suggestion == null ? (shortLap == null ? null : shortLap.medianMs()) : suggestion.medianMs(),
                        lap.timeMs() > 1, shortLap != null, shortLap == null ? null : shortLap.combinedMs()));
            }
            cars.add(new LapReview.Car(row.entryId(), row.driverName(), row.carNumber(), number, row.bestLapMs(),
                    marshalLaps.getOrDefault(row.entryId(), 0), lines));
        }
        return new LapReview(raceId, result.raceLabel(), locked, candidates, shorts, cars);
    }
}
