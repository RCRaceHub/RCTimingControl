package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.api.boards.dto.ForcedCloseDto;
import dev.monkeypatch.rctiming.api.boards.dto.RoundFastestLapDto;
import dev.monkeypatch.rctiming.domain.media.DriverMediaService;
import dev.monkeypatch.rctiming.query.boards.RaceBoardService;
import dev.monkeypatch.rctiming.query.boards.RaceHighlightsDto;
import dev.monkeypatch.rctiming.timing.LapOrder;
import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import dev.monkeypatch.rctiming.timing.dto.RaceClockDto;
import dev.monkeypatch.rctiming.timing.dto.SectorBoardDto;
import dev.monkeypatch.rctiming.timing.dto.SectorResultsDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Anonymous read API for one race: the live table, battles, sectors, position history, clock, countdown to a forced
 * close, highlights and driver pictures, for the boards, the overlay and outside tools. It has no
 * {@code @PreAuthorize}: GET /api/v1/boards/** is permitAll in SecurityConfig. The work is in {@link RaceBoardService};
 * the event-level boards are in {@link EventBoardController}.
 */
@RestController
@RequestMapping("/api/v1/boards/races/{raceId}")
public class RaceBoardController {

    private final RaceBoardService races;

    public RaceBoardController(RaceBoardService races) {
        this.races = races;
    }

    /** Seeds a board's live table before the first STOMP frame arrives. */
    @GetMapping("/live-timing")
    public List<LiveTimingRowDto> liveTiming(@PathVariable long raceId) {
        return races.liveTiming(raceId);
    }

    /**
     * The cars running close together in a race on track, with whether each gap is closing or growing (#505): the same
     * groups the race's {@code /topic/race/{raceId}/battles} frames carry, for a board or companion app that opens
     * mid-race. Empty when no cars are close or the race has no live timing.
     */
    @GetMapping("/battles")
    public List<BattleGroupDto> battles(@PathVariable long raceId) {
        return races.battles(raceId);
    }

    /**
     * The sector times of a race on a track with split decoders (#676): the same board the race's
     * {@code /topic/race/{raceId}/sectors} frames carry, for a page that opens mid-race. {@code sectorCount} is 0 when
     * the club has no split decoders, so a page shows no sector columns; rows are empty until a car has a lap with
     * every split.
     */
    @GetMapping("/sectors")
    public SectorBoardDto sectors(@PathVariable long raceId) {
        return races.sectors(raceId);
    }

    /**
     * The sector times saved when a race finished (#676): each car's best in every sector and every lap's sectors, for
     * the results page. {@code sectorCount} is 0 for a race with none, which is every race at a club with a single
     * decoder.
     */
    @GetMapping("/sector-results")
    public SectorResultsDto sectorResults(@PathVariable long raceId) {
        return races.sectorResults(raceId);
    }

    /**
     * Where each car stood at the end of every lap so far in a race on track, for the live position chart, led by
     * lap 0 (its grid place) where the crossing order is known. Empty when the race has no live state (not started, or
     * already finished: its stored result has the history).
     */
    @GetMapping("/position-history")
    public List<LapOrder.Place> positionHistory(@PathVariable long raceId) {
        return races.positionHistory(raceId);
    }

    /** The race clock, for the streaming overlay (#29); a viewer counts on locally while it is running. */
    @GetMapping("/clock")
    public RaceClockDto clock(@PathVariable long raceId) {
        return races.clock(raceId);
    }

    /**
     * Time left before the race is closed by force once its clock has run out, for the countdown on the cockpit and
     * referee screens. {@code closesInMs} is null while no limit is counting down. A lap that counts puts it back,
     * so the screen asks again every few seconds.
     */
    @GetMapping("/closes-in")
    public ForcedCloseDto closesIn(@PathVariable long raceId) {
        return new ForcedCloseDto(races.closesInMs(raceId).orElse(null));
    }

    /**
     * The fastest lap in the other finished heats of this race's round and class, for the overlay's ticker (the
     * running heat's own best comes from its live timing).
     */
    @GetMapping("/round-fastest-lap")
    public RoundFastestLapDto roundFastestLap(@PathVariable long raceId) {
        return races.roundFastestLap(raceId)
                .map(lap -> new RoundFastestLapDto(lap.lapMs(), lap.driverName()))
                .orElseGet(() -> new RoundFastestLapDto(null, null));
    }

    /**
     * The standouts of this heat and of its round for the overlay's ticker: most places gained and lost against the
     * grid, the best three and five lap average, the flying lap, the most improved on the driver's last heat and the
     * most consistent driver. The heat is live while it runs and from its stored result once it has finished.
     */
    @GetMapping("/highlights")
    public RaceHighlightsDto highlights(@PathVariable long raceId) {
        return races.highlights(raceId);
    }

    /**
     * The pictures and sponsors the public may see for the cars in a race (#520): headshot, car photo and the driver's
     * own sponsors. A driver whose name is not shown in full gets none (#265), and cars with nothing to show are left
     * out.
     */
    @GetMapping("/media")
    public List<DriverMediaService.PublicMedia> media(@PathVariable long raceId) {
        return races.media(raceId);
    }
}
