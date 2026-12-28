package dev.monkeypatch.rctiming.query.boards;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.club.LiveTimingSettings;
import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.event.PracticeRanking;
import dev.monkeypatch.rctiming.domain.race.RaceLabel;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.overlaytheme.OverlayThemeService;
import dev.monkeypatch.rctiming.domain.result.BoardTickerService;
import dev.monkeypatch.rctiming.domain.result.FinalsBoardService;
import dev.monkeypatch.rctiming.domain.result.LiveFinalService;
import dev.monkeypatch.rctiming.domain.result.LiveQualifyingService;
import dev.monkeypatch.rctiming.domain.result.PodiumBoardService;
import dev.monkeypatch.rctiming.domain.result.QualifyingTableService;
import dev.monkeypatch.rctiming.domain.round.AutoRunService;
import dev.monkeypatch.rctiming.domain.round.FinalLegsService;
import dev.monkeypatch.rctiming.domain.sponsor.EventSponsorService;
import dev.monkeypatch.rctiming.domain.sponsor.OverlayThemeSponsor;
import dev.monkeypatch.rctiming.domain.sponsor.OverlayThemeSponsorService;
import dev.monkeypatch.rctiming.domain.sponsor.Sponsor;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.query.racecontrol.FinalLegsDto;
import dev.monkeypatch.rctiming.query.racecontrol.ResultSnapshotQuery;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the spectator boards show for an event: now and next, results, qualifying, live qualifying, finals, podium,
 * the overlay ticker and sponsors (L12). Every method takes an optional event id and resolves it as
 * {@link BoardQuery#resolveEvent} does, so a board with no id follows the event racing now. Public reads: the names
 * are the ones the public may see (#265).
 *
 * <p>Called by {@code EventBoardController} on a request thread. It has no transaction of its own: the services and
 * queries it calls each read what they need, and the live tables come from the timing thread's in-memory state, so
 * a board is a view of a moment, not one snapshot. Nothing here writes.
 */
@Service
public class EventBoardService {

    private final BoardQuery boardQuery;
    private final ResultSnapshotQuery resultSnapshotQuery;
    private final LapTimingService lapTimingService;
    private final PublicNames publicNames;
    private final QualifyingTableService qualifyingTableService;
    private final AutoRunService autoRunService;
    private final BoardTickerService boardTickerService;
    private final FinalLegsService finalLegsService;
    private final FinalsBoardService finalsBoardService;
    private final PodiumBoardService podiumBoardService;
    private final LiveQualifyingService liveQualifyingService;
    private final LiveFinalService liveFinalService;
    private final ClubProfileService clubProfileService;
    private final EventSponsorService eventSponsorService;
    private final OverlayThemeSponsorService overlayThemeSponsorService;
    private final ExperimentalSettingsService experimental;
    private final OverlayThemeService overlayThemeService;

    public EventBoardService(BoardQuery boardQuery,
                             ResultSnapshotQuery resultSnapshotQuery,
                             LapTimingService lapTimingService,
                             PublicNames publicNames,
                             QualifyingTableService qualifyingTableService,
                             AutoRunService autoRunService,
                             BoardTickerService boardTickerService,
                             FinalLegsService finalLegsService,
                             FinalsBoardService finalsBoardService,
                             PodiumBoardService podiumBoardService,
                             LiveQualifyingService liveQualifyingService,
                             LiveFinalService liveFinalService,
                             ClubProfileService clubProfileService,
                             EventSponsorService eventSponsorService,
                             OverlayThemeSponsorService overlayThemeSponsorService,
                             ExperimentalSettingsService experimental,
                             OverlayThemeService overlayThemeService) {
        this.boardQuery = boardQuery;
        this.resultSnapshotQuery = resultSnapshotQuery;
        this.lapTimingService = lapTimingService;
        this.publicNames = publicNames;
        this.qualifyingTableService = qualifyingTableService;
        this.autoRunService = autoRunService;
        this.boardTickerService = boardTickerService;
        this.finalLegsService = finalLegsService;
        this.finalsBoardService = finalsBoardService;
        this.podiumBoardService = podiumBoardService;
        this.liveQualifyingService = liveQualifyingService;
        this.liveFinalService = liveFinalService;
        this.clubProfileService = clubProfileService;
        this.eventSponsorService = eventSponsorService;
        this.overlayThemeSponsorService = overlayThemeSponsorService;
        this.experimental = experimental;
        this.overlayThemeService = overlayThemeService;
    }

    /**
     * The race on track, the next and the last finished, plus auto run's countdown when it is on.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    public NowNextDto nowNext(Long eventId) {
        return boardQuery.resolveEvent(eventId)
                .map(event -> new NowNextDto(
                        event.id(),
                        event.name(),
                        boardQuery.currentRace(event.id()).orElse(null),
                        boardQuery.nextRace(event.id()).orElse(null),
                        boardQuery.lastCompletedRace(event.id()).orElse(null),
                        autoRunService.boardView(event.id()).orElse(null)))
                .orElse(new NowNextDto(null, null, null, null, null, null));
    }

    /** @param eventId the event to show; defaults to the event racing now, else the latest in progress */
    public ResultsBoardDto results(Long eventId) {
        return boardQuery.resolveEvent(eventId)
                .map(event -> {
                    BoardRaceDto race = boardQuery.lastCompletedRace(event.id()).orElse(null);
                    return new ResultsBoardDto(event.id(), event.name(), race, resultRows(race),
                            legsOf(event.id(), race));
                })
                .orElse(new ResultsBoardDto(null, null, null, List.of(), null));
    }

    /** @param eventId the event to show; defaults to the event racing now, else the latest in progress */
    public QualifyingBoardDto qualifying(Long eventId) {
        return boardQuery.resolveEvent(eventId)
                .map(event -> new QualifyingBoardDto(event.id(), event.name(),
                        qualifyingTableService.forEventPublic(event.id())))
                .orElse(new QualifyingBoardDto(null, null, List.of()));
    }

    /**
     * The qualifying table of the class on track with the running heat counted from its live positions (#480). When
     * no qualifying heat is running it shows the one that finished last, so the table keeps who moved, and stays up
     * as the final qualifying standings while the finals run.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    public LiveQualifyingDto liveQualifying(Long eventId) {
        return boardQuery.resolveEvent(eventId).map(event -> {
            BoardRaceDto running = boardQuery.currentRace(event.id()).orElse(null);
            if (running != null && "QUALIFIER".equals(running.roundType())) {
                List<LiveTimingRowDto> live = lapTimingService.peek(running.raceId())
                        .map(LiveRaceState::calculatePositions).orElse(List.of());
                return liveTable(event, "LIVE", running, live);
            }
            if (running != null && "PRACTICE".equals(running.roundType())) {
                Map<Long, List<Long>> lapTimes = lapTimingService.peek(running.raceId())
                        .map(EventBoardService::liveLapTimes).orElse(Map.of());
                return practiceTable(event, "LIVE", running, lapTimes);
            }
            if (running != null && "FINAL".equals(running.roundType())) {
                List<LiveTimingRowDto> live = lapTimingService.peek(running.raceId())
                        .map(LiveRaceState::calculatePositions).orElse(List.of());
                Optional<LiveQualifyingDto> table = finalTable(event, "LIVE", running, live);
                if (table.isPresent()) {
                    return table.get();
                }
            }
            // Between races the final that finished last stays up until another race finishes. A final with
            // nothing to show (no passing yet, abandoned) falls through to the tables below, so the board is never empty
            BoardRaceDto lastRace = boardQuery.lastCompletedRace(event.id()).orElse(null);
            if (lastRace != null && "FINAL".equals(lastRace.roundType())) {
                Optional<LiveQualifyingDto> table = finalTable(event, "FINISHED", lastRace, null);
                if (table.isPresent()) {
                    return table.get();
                }
            }
            // Not a qualifying heat on track: keep the last qualifying heat's table up, including while the finals
            // run, so the board is never empty once qualifying has been raced
            BoardRaceDto last = boardQuery.lastCompletedQualifier(event.id()).orElse(null);
            if (last != null) {
                return liveTable(event, "FINISHED", last, null);
            }
            // No qualifying yet: the practice table, if the event has practised
            BoardRaceDto practice = boardQuery.lastCompletedPractice(event.id()).orElse(null);
            if (practice != null) {
                return practiceTable(event, "FINISHED", practice, null);
            }
            return LiveQualifyingDto.none(event.id(), event.name());
        }).orElse(LiveQualifyingDto.none(null, null));
    }

    private LiveQualifyingDto liveTable(BoardQuery.BoardEvent event, String phase, BoardRaceDto race,
                                        List<LiveTimingRowDto> liveRows) {
        return liveQualifyingService.forHeat(race.raceId(), liveRows)
                .map(tables -> new LiveQualifyingDto(event.id(), event.name(), phase, race.raceId(), race.label(),
                        race.className(), race.roundNumber(), "QUALIFIER", null, null, null, null,
                        tables.rows(), tables.roundRows()))
                .orElse(LiveQualifyingDto.none(event.id(), event.name()));
    }

    private LiveQualifyingDto practiceTable(BoardQuery.BoardEvent event, String phase, BoardRaceDto race,
                                            Map<Long, List<Long>> lapTimes) {
        PracticeRanking ranking = boardQuery.practiceRanking(event.id());
        return liveQualifyingService.forPracticeHeat(race.raceId(), lapTimes, ranking)
                .map(tables -> new LiveQualifyingDto(event.id(), event.name(), phase, race.raceId(), race.label(),
                        race.className(), race.roundNumber(), "PRACTICE", ranking.label(), null, null, null,
                        tables.rows(), tables.roundRows()))
                .orElse(LiveQualifyingDto.none(event.id(), event.name()));
    }

    private Optional<LiveQualifyingDto> finalTable(BoardQuery.BoardEvent event, String phase, BoardRaceDto race,
                                                   List<LiveTimingRowDto> liveRows) {
        return liveFinalService.forLeg(race.raceId(), liveRows)
                .map(t -> new LiveQualifyingDto(event.id(), event.name(), phase, race.raceId(), race.label(),
                        race.className(), t.leg(), "FINAL", null, race.className() + " " + t.finalLetter() + " final"
                                + RaceLabel.finalsRoundSuffix(race.finalsRound()),
                        "Leg " + t.leg() + " of " + t.legs(), "Combined", t.rows(), t.roundRows()));
    }

    /** The lap times of every car in a running heat, by entry id. */
    private static Map<Long, List<Long>> liveLapTimes(LiveRaceState state) {
        Map<Long, List<Long>> times = new HashMap<>();
        for (LiveTimingRowDto row : state.calculatePositions()) {
            times.put(row.entryId(), state.lapTimesSnapshot(row.entryId()));
        }
        return times;
    }

    /** @param eventId the event to show; defaults to the event racing now, else the latest in progress */
    public FinalsBoardDto finals(Long eventId) {
        return boardQuery.resolveEvent(eventId)
                .map(event -> new FinalsBoardDto(event.id(), event.name(), finalsBoardService.forEventPublic(event.id())))
                .orElse(new FinalsBoardDto(null, null, List.of()));
    }

    /**
     * Each class's podium and category leaders, for the podium page.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    public PodiumBoardDto podium(Long eventId) {
        return boardQuery.resolveEvent(eventId)
                .map(event -> new PodiumBoardDto(event.id(), event.name(),
                        podiumBoardService.forEventPublic(event.id())))
                .orElse(new PodiumBoardDto(null, null, List.of()));
    }

    /**
     * What the overlay's ticker scrolls: the next race, its drivers and marshals, and each class's top qualifier.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    public TickerDto ticker(Long eventId) {
        return boardQuery.resolveEvent(eventId)
                .map(event -> boardTickerService.forEvent(event.id()))
                .orElse(new TickerDto(null, List.of(), List.of(), List.of(), false, List.of()));
    }

    /**
     * The sponsors for the overlay's sponsor bar (#518), in display order: the overlay theme's own sponsors when a
     * {@code themeId} is given and that theme has any, otherwise the event's. Empty when no event is found.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     * @param themeId the overlay theme the overlay was opened with ({@code ?look=ID}), if any; a theme that is gone
     *     or has no sponsors falls back to the event's
     */
    public List<? extends Sponsor> sponsors(Long eventId, Long themeId) {
        if (themeId != null) {
            List<OverlayThemeSponsor> own = overlayThemeSponsorService.listForOverlay(themeId);
            if (!own.isEmpty()) {
                return own;
            }
        }
        return boardQuery.resolveEvent(eventId)
                .map(event -> eventSponsorService.list(event.id()))
                .orElse(List.of());
    }

    /**
     * The sponsors for the Sponsors board page, which the screens show when racing is quiet: the event's own, or when it
     * has none the club's default overlay theme's. Empty when no event is found or neither has any. Called on request
     * threads by the board and on the screens hook's thread, so it only reads.
     *
     * @param eventId the event to show; defaults to the event racing now, else the latest in progress
     */
    public List<? extends Sponsor> sponsorsPageList(Long eventId) {
        List<? extends Sponsor> own = sponsors(eventId, null);
        if (!own.isEmpty()) {
            return own;
        }
        return overlayThemeService.getDefault()
                .map(theme -> overlayThemeSponsorService.listForOverlay(theme.getId()))
                .orElse(List.of());
    }

    /**
     * Whether the experiment {@code liveCarImages} is on, so the Live Race board draws large car photos sized to the
     * heat. Read on a request thread by {@code GET /boards/settings}, which is anonymous, so the board cannot ask the
     * officials-only experiments endpoint itself.
     */
    public boolean scaleCarImages() {
        return experimental.isOn("liveCarImages");
    }

    /** The club's thresholds the boards draw with (#505). */
    public LiveTimingSettings settings() {
        return clubProfileService.liveTimingSettings();
    }

    /** The final's combined result when the race is one of its legs, matched by class name and letter; else null. */
    private FinalLegsDto legsOf(long eventId, BoardRaceDto race) {
        if (race == null || race.finalLetter() == null) {
            return null;
        }
        return finalLegsService.forEventPublic(eventId).stream()
                .filter(legs -> legs.className().equals(race.className())
                        && legs.finalLetter().equals(race.finalLetter()))
                .findFirst().orElse(null);
    }

    private List<ResultSnapshotDto.ResultRow> resultRows(BoardRaceDto race) {
        return race == null ? List.of() : resultRows(race.raceId());
    }

    private List<ResultSnapshotDto.ResultRow> resultRows(long raceId) {
        try {
            return publicNames.rows(resultSnapshotQuery.load(raceId).positions());
        } catch (EntityNotFoundException e) {
            // Finished but not yet snapshotted
            return List.of();
        }
    }
}
