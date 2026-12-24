package dev.monkeypatch.rctiming.query.boards;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.media.DriverMediaService;
import dev.monkeypatch.rctiming.domain.result.RaceHighlightsService;
import dev.monkeypatch.rctiming.query.racecontrol.LapSectorQuery;
import dev.monkeypatch.rctiming.timing.LapOrder;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LastLapTimeout;
import dev.monkeypatch.rctiming.timing.RaceClockService;
import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import dev.monkeypatch.rctiming.timing.dto.RaceClockDto;
import dev.monkeypatch.rctiming.timing.dto.SectorBoardDto;
import dev.monkeypatch.rctiming.timing.dto.SectorResultsDto;
import dev.monkeypatch.rctiming.timing.split.LiveSectorService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * What a board, the overlay or an outside tool can read about one race: its live table, battles, sectors, position
 * history, clock, countdown to a forced close, highlights and driver pictures. The one place the race-level read
 * surface is gathered, so a controller calls this and not eight services (#1054), and the public data API (#1051)
 * builds on it.
 *
 * <p>Called by {@code RaceBoardController} on a request thread. The live parts (table, battles, sectors, positions,
 * clock, countdown) read the timing thread's in-memory state and are empty or null for a race that is not live; the
 * rest read stored results. No transaction of its own and nothing here writes.
 */
@Service
public class RaceBoardService {

    private final LapTimingService lapTimingService;
    private final LiveSectorService liveSectorService;
    private final LapSectorQuery lapSectorQuery;
    private final RaceClockService raceClockService;
    private final LastLapTimeout lastLapTimeout;
    private final RaceHighlightsService raceHighlightsService;
    private final DriverMediaService driverMediaService;

    public RaceBoardService(LapTimingService lapTimingService,
                            LiveSectorService liveSectorService,
                            LapSectorQuery lapSectorQuery,
                            RaceClockService raceClockService,
                            LastLapTimeout lastLapTimeout,
                            RaceHighlightsService raceHighlightsService,
                            DriverMediaService driverMediaService) {
        this.lapTimingService = lapTimingService;
        this.liveSectorService = liveSectorService;
        this.lapSectorQuery = lapSectorQuery;
        this.raceClockService = raceClockService;
        this.lastLapTimeout = lastLapTimeout;
        this.raceHighlightsService = raceHighlightsService;
        this.driverMediaService = driverMediaService;
    }

    /** Seeds a board's live table before the first STOMP frame arrives. */
    public List<LiveTimingRowDto> liveTiming(long raceId) {
        return lapTimingService.derivedPositions(raceId);
    }

    /**
     * The cars running close together in a race on track, with whether each gap is closing or growing (#505): the same
     * groups the race's {@code /topic/race/{raceId}/battles} frames carry, for a board or companion app that opens
     * mid-race. Empty when no cars are close or the race has no live timing.
     */
    public List<BattleGroupDto> battles(long raceId) {
        return lapTimingService.battlesOf(raceId);
    }

    /**
     * The sector times of a race on a track with split decoders (#676): the same board the race's
     * {@code /topic/race/{raceId}/sectors} frames carry, for a page that opens mid-race. {@code sectorCount} is 0 when
     * the club has no split decoders, so a page shows no sector columns; rows are empty until a car has a lap with
     * every split.
     */
    public SectorBoardDto sectors(long raceId) {
        return liveSectorService.boardOf(raceId);
    }

    /**
     * The sector times saved when a race finished (#676): each car's best in every sector and every lap's sectors, for
     * the results page. {@code sectorCount} is 0 for a race with none, which is every race at a club with a single
     * decoder.
     */
    public SectorResultsDto sectorResults(long raceId) {
        return lapSectorQuery.resultsOf(raceId);
    }

    /**
     * Where each car stood at the end of every lap so far in a race on track, for the live position chart, led by
     * lap 0 (its grid place) where the crossing order is known. Empty when the race has no live state (not started, or
     * already finished: its stored result has the history).
     */
    public List<LapOrder.Place> positionHistory(long raceId) {
        return lapTimingService.peek(raceId)
                .map(state -> state.lapOrder().places())
                .orElse(List.of());
    }

    /**
     * The race clock, for the streaming overlay (#29); a viewer counts on locally while it is running.
     *
     * @throws EntityNotFoundException (404) if there is no such race
     */
    public RaceClockDto clock(long raceId) {
        return raceClockService.clockWithStart(raceId)
                .orElseThrow(() -> new EntityNotFoundException("Race not found: " + raceId));
    }

    /**
     * Milliseconds left before the race is closed by force once its clock has run out, for the countdown on the
     * cockpit and referee screens; empty while no limit is counting down. A lap that counts puts it back, so a screen
     * asks again every few seconds.
     */
    public Optional<Long> closesInMs(long raceId) {
        return lastLapTimeout.closesInMs(raceId);
    }

    /**
     * The fastest lap in the other finished heats of this race's round and class, for the overlay's ticker (the
     * running heat's own best comes from its live timing); empty when no other heat has a timed lap.
     */
    public Optional<RaceHighlightsService.FastestLap> roundFastestLap(long raceId) {
        return raceHighlightsService.roundFastestLap(raceId);
    }

    /**
     * The standouts of this heat and of its round for the overlay's ticker: most places gained and lost against the
     * grid, the best three and five lap average, the flying lap, the most improved on the driver's last heat and the
     * most consistent driver. The heat is live while it runs and from its stored result once it has finished.
     */
    public RaceHighlightsDto highlights(long raceId) {
        return raceHighlightsService.forRace(raceId);
    }

    /**
     * The pictures and sponsors the public may see for the cars in a race (#520): headshot, car photo and the driver's
     * own sponsors. A driver whose name is not shown in full gets none (#265), and cars with nothing to show are left
     * out.
     */
    public List<DriverMediaService.PublicMedia> media(long raceId) {
        return List.copyOf(driverMediaService.publicForRace(raceId).values());
    }
}
