package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.api.boards.dto.BoardSettingsDto;
import dev.monkeypatch.rctiming.api.boards.dto.SponsorDto;
import dev.monkeypatch.rctiming.domain.club.LiveTimingSettings;
import dev.monkeypatch.rctiming.query.boards.EventBoardService;
import dev.monkeypatch.rctiming.query.boards.FinalsBoardDto;
import dev.monkeypatch.rctiming.query.boards.LiveQualifyingDto;
import dev.monkeypatch.rctiming.query.boards.NowNextDto;
import dev.monkeypatch.rctiming.query.boards.PodiumBoardDto;
import dev.monkeypatch.rctiming.query.boards.QualifyingBoardDto;
import dev.monkeypatch.rctiming.query.boards.ResultsBoardDto;
import dev.monkeypatch.rctiming.query.boards.TickerDto;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringBoardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Anonymous read API for the event-level spectator boards on a venue TV (L12): now and next, results, qualifying,
 * finals, podium, ticker and sponsors. It has no {@code @PreAuthorize}: GET /api/v1/boards/** is permitAll in
 * SecurityConfig. Every board takes an optional {@code eventId} and, without one, follows the event racing now, else
 * the latest in progress. The work is in {@link EventBoardService}; the per-race reads are in
 * {@link RaceBoardController}. Live updates come from the race's STOMP topics, which anonymous clients may subscribe to.
 */
@RestController
@RequestMapping("/api/v1/boards")
public class EventBoardController {

    private final EventBoardService boards;
    private final ScrutineeringBoardService scrutineeringBoard;

    public EventBoardController(EventBoardService boards, ScrutineeringBoardService scrutineeringBoard) {
        this.boards = boards;
        this.scrutineeringBoard = scrutineeringBoard;
    }

    /**
     * The race on track, the next and the last finished, plus auto run's countdown when it is on.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    @GetMapping("/now-next")
    public NowNextDto nowNext(@RequestParam(required = false) Long eventId) {
        return boards.nowNext(eventId);
    }

    /**
     * The next heats with a tick for each driver whose scrutineering checks are done (#1163). Only ticks are shown,
     * never failures. {@code collecting} is false when the event does not use scrutineering.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    @GetMapping("/scrutineering")
    public ScrutineeringBoardService.PublicBoard scrutineering(@RequestParam(required = false) Long eventId) {
        return scrutineeringBoard.publicBoard(eventId);
    }

    /** @param eventId the event to show; defaults to the event racing now, else the latest in progress */
    @GetMapping("/results")
    public ResultsBoardDto results(@RequestParam(required = false) Long eventId) {
        return boards.results(eventId);
    }

    /** @param eventId the event to show; defaults to the event racing now, else the latest in progress */
    @GetMapping("/qualifying")
    public QualifyingBoardDto qualifying(@RequestParam(required = false) Long eventId) {
        return boards.qualifying(eventId);
    }

    /**
     * The qualifying table of the class on track with the running heat counted from its live positions (#480). When
     * no qualifying heat is running it shows the one that finished last, so the table keeps who moved, and stays up
     * as the final qualifying standings while the finals run.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    @GetMapping("/live-qualifying")
    public LiveQualifyingDto liveQualifying(@RequestParam(required = false) Long eventId) {
        return boards.liveQualifying(eventId);
    }

    /** @param eventId the event to show; defaults to the event racing now, else the latest in progress */
    @GetMapping("/finals")
    public FinalsBoardDto finals(@RequestParam(required = false) Long eventId) {
        return boards.finals(eventId);
    }

    /**
     * Each class's podium and category leaders, for the podium page.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    @GetMapping("/podium")
    public PodiumBoardDto podium(@RequestParam(required = false) Long eventId) {
        return boards.podium(eventId);
    }

    /**
     * What the overlay's ticker scrolls: the next race, its drivers and marshals, and each class's top qualifier.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    @GetMapping("/ticker")
    public TickerDto ticker(@RequestParam(required = false) Long eventId) {
        return boards.ticker(eventId);
    }

    /**
     * The sponsors for the overlay's sponsor bar (#518), in display order. Names and logos only. The overlay theme's
     * own sponsors when a {@code themeId} is given and that theme has any, otherwise the event's.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     * @param themeId the overlay theme the overlay was opened with ({@code ?look=ID}), if any; a theme that is gone
     *     or has no sponsors falls back to the event's
     */
    @GetMapping("/sponsors")
    public List<SponsorDto> sponsors(@RequestParam(required = false) Long eventId,
                                     @RequestParam(required = false) Long themeId) {
        return boards.sponsors(eventId, themeId).stream().map(SponsorDto::from).toList();
    }

    /**
     * The sponsors for the Sponsors page the screens show when racing is quiet: the event's, or when it has none the
     * club's default overlay theme's.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    @GetMapping("/sponsors-page")
    public List<SponsorDto> sponsorsPage(@RequestParam(required = false) Long eventId) {
        return boards.sponsorsPageList(eventId).stream().map(SponsorDto::from).toList();
    }

    /**
     * The club's thresholds the boards draw with (#505): how near the car ahead is shown as close, and how far past its
     * average lap a car is before its lap bar turns red. The battle thresholds are applied on the server, so they are
     * not here. The address options such as {@code close=} still override these on a board.
     */
    @GetMapping("/settings")
    public BoardSettingsDto settings() {
        LiveTimingSettings s = boards.settings();
        return new BoardSettingsDto(s.closeGapMs(), s.lateMarginMs(), s.truncateToHundredths(),
                s.hiddenRowIcons(), boards.scaleCarImages());
    }
}
