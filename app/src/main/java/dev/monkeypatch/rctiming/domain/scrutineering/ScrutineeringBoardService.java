package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.query.boards.BoardQuery;
import dev.monkeypatch.rctiming.query.racecontrol.RaceEntriesQuery;
import dev.monkeypatch.rctiming.query.racecontrol.RaceEntryDto;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderItemDto;
import dev.monkeypatch.rctiming.query.racecontrol.RunOrderQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the scrutineer screen shows (#1156): the events that collect checks, and for one event the races whose checks
 * are open, each with its drivers and where every checklist item stands. A heat's checks open two races earlier and
 * close when it starts, so the open races are the one on the grid or track (if any) and the next two to run, counting
 * every non-practice race of the run order. Runs on the write connection because looking at a race for the first time
 * copies the class checklist and draws its random picks.
 */
@Service
@Transactional
public class ScrutineeringBoardService {

    /** How many races of the run order are open for checking at once: the current one and the two after it. */
    static final int OPEN_RACES = 3;

    private static final Set<String> NOT_FINISHED = Set.of("PENDING", "GRID", "RUNNING", "STOPPED");

    /** An event that collects checks. */
    public record EventSummary(long id, String name, boolean holds) {}

    /** One driver on a race and where their checks stand. */
    public record BoardDriver(long entryId, String name, String carNumber, Integer gridPosition,
                              List<String> transponders, boolean cleared, boolean failed,
                              List<ScrutineeringCheckService.ItemStatus> items) {}

    /** One open race with its drivers. */
    public record BoardRace(long raceId, long roundId, String label, String status, boolean held,
                            List<BoardDriver> drivers) {}

    /** One finished race with the drivers that have post-race items to check. */
    public record PostRaceRace(long raceId, String label, List<BoardDriver> drivers) {}

    /** One driver on the public board: the name the public may see, the car number and whether every needed check is passed. Never a failure. */
    public record PublicDriver(String name, String carNumber, boolean checked) {}

    /** One open race on the public board. */
    public record PublicRace(String label, String status, List<PublicDriver> drivers) {}

    /** The public board: the event and its open races, empty while the event does not collect checks. */
    public record PublicBoard(Long eventId, String eventName, boolean collecting, List<PublicRace> races) {}

    private final EventRepository events;
    private final RaceRepository races;
    private final RunOrderQuery runOrder;
    private final RaceEntriesQuery raceEntries;
    private final ScrutineeringCheckService checks;
    private final ScrutineeringHoldService holds;
    private final ExperimentalSettingsService experiments;
    private final BoardQuery boardQuery;
    private final PublicNames publicNames;

    public ScrutineeringBoardService(EventRepository events, RaceRepository races, RunOrderQuery runOrder,
                                     RaceEntriesQuery raceEntries, ScrutineeringCheckService checks,
                                     ScrutineeringHoldService holds, ExperimentalSettingsService experiments,
                                     BoardQuery boardQuery, PublicNames publicNames) {
        this.events = events;
        this.races = races;
        this.runOrder = runOrder;
        this.raceEntries = raceEntries;
        this.checks = checks;
        this.holds = holds;
        this.experiments = experiments;
        this.boardQuery = boardQuery;
        this.publicNames = publicNames;
    }

    /** The events that collect checks and are open or under way; empty while the experiment is off. */
    @Transactional(readOnly = true)
    public List<EventSummary> collectingEvents() {
        if (!experiments.isOn("scrutineering")) {
            return List.of();
        }
        return events.findAll().stream()
                .filter(e -> e.getScrutineeringMode().collects())
                .filter(e -> e.getStatus() == EventStatus.OPEN || e.getStatus() == EventStatus.ENTRIES_CLOSED
                        || e.getStatus() == EventStatus.IN_PROGRESS)
                .map(e -> new EventSummary(e.getId(), e.getName(), e.getScrutineeringMode().holds()))
                .toList();
    }

    /**
     * What the spectator board shows (#1163): the open races of the event the boards follow, each driver with a tick
     * once every check they need has passed. It carries only whether a driver is checked, never a failure, a note or a
     * transponder, and names go through {@link PublicNames}. Looking at it can draw the round's random picks, as
     * the scrutineer's screen does. Empty and {@code collecting=false} when scrutineering is off for the event.
     *
     * @param requested the event to show; the one racing now, else the latest in progress, when null
     */
    public PublicBoard publicBoard(Long requested) {
        BoardQuery.BoardEvent event = boardQuery.resolveEvent(requested).orElse(null);
        if (event == null) {
            return new PublicBoard(null, null, false, List.of());
        }
        List<BoardRace> open = openRaces(event.id());
        List<Long> entryIds = open.stream().flatMap(r -> r.drivers().stream()).map(BoardDriver::entryId).toList();
        Map<Long, Long> competitors = boardQuery.competitorIds(entryIds);
        PublicNames.Snapshot names = publicNames.snapshot();
        List<PublicRace> races = open.stream()
                .map(r -> new PublicRace(r.label(), r.status(), r.drivers().stream()
                        .map(d -> new PublicDriver(names.of(competitors.get(d.entryId()), d.name(), d.carNumber()),
                                d.carNumber(), d.cleared() && !d.failed() && d.items().stream().anyMatch(
                                        ScrutineeringCheckService.ItemStatus::required)))
                        .toList()))
                .toList();
        boolean collecting = experiments.isOn("scrutineering")
                && events.getOrThrow(event.id()).getScrutineeringMode().collects();
        return new PublicBoard(event.id(), event.name(), collecting, races);
    }

    /** The open races of an event with their drivers, in run order. Empty when the event does not collect checks. */
    public List<BoardRace> openRaces(long eventId) {
        Event event = events.getOrThrow(eventId);
        if (!experiments.isOn("scrutineering") || !event.getScrutineeringMode().collects()) {
            return List.of();
        }
        return runOrder.findForEvent(eventId).stream()
                .filter(i -> !"PRACTICE".equals(i.roundType()) && NOT_FINISHED.contains(i.status()))
                .limit(OPEN_RACES)
                .map(this::boardRace)
                .toList();
    }

    /**
     * The last {@value #OPEN_RACES} finished races of the event (newest first) with the drivers whose class has
     * post-race checks, each item's latest post-race result. Empty when the event does not collect checks.
     */
    public List<PostRaceRace> postRaceRaces(long eventId) {
        Event event = events.getOrThrow(eventId);
        if (!experiments.isOn("scrutineering") || !event.getScrutineeringMode().collects()) {
            return List.of();
        }
        List<RunOrderItemDto> finished = runOrder.findForEvent(eventId).stream()
                .filter(i -> !"PRACTICE".equals(i.roundType()) && "FINISHED".equals(i.status()))
                .toList();
        List<PostRaceRace> out = new java.util.ArrayList<>();
        for (int i = finished.size() - 1; i >= 0 && out.size() < OPEN_RACES; i--) {
            RunOrderItemDto item = finished.get(i);
            List<BoardDriver> drivers = raceEntries.findForRace(item.raceId()).stream()
                    .map(d -> postRaceDriver(d, item.raceId()))
                    .filter(d -> !d.items().isEmpty()).toList();
            if (!drivers.isEmpty()) {
                out.add(new PostRaceRace(item.raceId(), label(item), drivers));
            }
        }
        return out;
    }

    private BoardDriver postRaceDriver(RaceEntryDto driver, long raceId) {
        List<ScrutineeringCheckService.ItemStatus> items = checks.postRaceStatusFor(driver.entryId(), raceId);
        boolean failed = items.stream().anyMatch(s -> s.state() == ScrutineeringCheckService.ItemState.FAILED);
        boolean cleared = items.stream().allMatch(s -> s.state() == ScrutineeringCheckService.ItemState.PASSED);
        return new BoardDriver(driver.entryId(), driver.racerName(), driver.carNumber(), driver.gridPosition(),
                driver.transponders(), cleared, failed, items);
    }

    private static String label(RunOrderItemDto item) {
        return item.className() + " "
                + (item.finalLetter() != null ? "Final " + item.finalLetter() : "Heat " + item.heatNumber());
    }

    private BoardRace boardRace(RunOrderItemDto item) {
        Race race = races.getOrThrow(item.raceId());
        List<BoardDriver> drivers = raceEntries.findForRace(item.raceId()).stream()
                .map(d -> boardDriver(d, item.raceId())).toList();
        return new BoardRace(item.raceId(), race.getRoundId(), label(item), item.status(), holds.isHeld(race), drivers);
    }

    private BoardDriver boardDriver(RaceEntryDto driver, long raceId) {
        List<ScrutineeringCheckService.ItemStatus> items = checks.statusFor(driver.entryId(), raceId);
        boolean failed = items.stream().anyMatch(s -> s.state() == ScrutineeringCheckService.ItemState.FAILED);
        boolean cleared = items.stream().filter(ScrutineeringCheckService.ItemStatus::required)
                .allMatch(s -> s.state() == ScrutineeringCheckService.ItemState.PASSED);
        return new BoardDriver(driver.entryId(), driver.racerName(), driver.carNumber(), driver.gridPosition(),
                driver.transponders(), cleared, failed, items);
    }
}
