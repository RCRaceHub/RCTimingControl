package dev.monkeypatch.rctiming.api.scrutineering;

import dev.monkeypatch.rctiming.api.scrutineering.dto.ItemStatusDto;
import dev.monkeypatch.rctiming.api.scrutineering.dto.RecordCheckRequest;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.api.scrutineering.dto.PostRaceRaceDto;
import dev.monkeypatch.rctiming.api.scrutineering.dto.ScrutineerBoardDto;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringBoardService;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringBoardService.EventSummary;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringCheckService;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringHoldService;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringPickService;
import dev.monkeypatch.rctiming.api.scrutineering.dto.PickDto;
import dev.monkeypatch.rctiming.api.scrutineering.dto.AddPickRequest;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.ScrutineerOrAdmin;
import dev.monkeypatch.rctiming.security.ScrutineeringStaff;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Recording and reading scrutineering checks (#1156), under {@code /api/v1/scrutineering}. This is the address a
 * scrutineer-only account is allowed to reach. Reading is open to scrutineers, directors, referees and admins;
 * recording is for scrutineers and admins.
 */
@RestController
@RequestMapping("/api/v1/scrutineering")
@ScrutineeringStaff
public class ScrutineeringController {

    private final ScrutineeringCheckService checks;
    private final ScrutineeringHoldService holds;
    private final ScrutineeringPickService picks;
    private final ScrutineeringBoardService board;

    public ScrutineeringController(ScrutineeringCheckService checks, ScrutineeringHoldService holds,
                                   ScrutineeringPickService picks, ScrutineeringBoardService board) {
        this.board = board;
        this.checks = checks;
        this.holds = holds;
        this.picks = picks;
    }

    /** The events that collect checks and are open or under way. {@code GET}; empty while the experiment is off. */
    @GetMapping("/events")
    public List<EventSummary> events() {
        return board.collectingEvents();
    }

    /**
     * The races whose checks are open (the current race and the next two) with their drivers and each item's state.
     * {@code GET}; 404 for an unknown event; empty when the event does not collect checks.
     */
    @GetMapping("/events/{eventId}/open-races")
    public List<ScrutineerBoardDto> openRaces(@PathVariable Long eventId) {
        return board.openRaces(eventId).stream().map(ScrutineerBoardDto::from).toList();
    }

    /**
     * The last finished races of the event (newest first) with the drivers that have post-race items to check.
     * {@code GET}; 404 for an unknown event; empty when the event does not collect checks.
     */
    @GetMapping("/events/{eventId}/post-race")
    public List<PostRaceRaceDto> postRace(@PathVariable Long eventId) {
        return board.postRaceRaces(eventId).stream().map(PostRaceRaceDto::from).toList();
    }

    /** Where each checklist item stands for an entry in a race. {@code GET}; 404 for an unknown entry. */
    @GetMapping("/entries/{entryId}/races/{raceId}/status")
    public List<ItemStatusDto> status(@PathVariable Long entryId, @PathVariable Long raceId) {
        return checks.statusFor(entryId, raceId).stream().map(ItemStatusDto::from).toList();
    }

    /**
     * Records a check, lifts the race's hold if that was the last one needed, and answers with the entry's status. {@code POST}; scrutineer or admin; 404 for
     * an unknown entry; 409 if the event is not collecting checks or the item is not on the entry's checklist.
     */
    @Audited("audit_log")
    @PostMapping("/entries/{entryId}/checks")
    @ScrutineerOrAdmin
    @ResponseStatus(HttpStatus.CREATED)
    public List<ItemStatusDto> record(@PathVariable Long entryId, @Valid @RequestBody RecordCheckRequest request) {
        checks.record(CurrentOfficial.actor(), entryId, request.itemId(), request.raceId(), request.result(),
                request.postRace(), request.note());
        if (request.postRace()) {
            return checks.postRaceStatusFor(entryId, request.raceId()).stream().map(ItemStatusDto::from).toList();
        }
        holds.releaseIfCleared(request.raceId());
        return status(entryId, request.raceId());
    }

    /** The random picks of a round, drawn on first look. {@code GET}; any scrutineering role. */
    @GetMapping("/rounds/{roundId}/picks")
    public List<PickDto> picks(@PathVariable Long roundId) {
        return picks.picksOf(roundId).stream().map(PickDto::from).toList();
    }

    /** Draws one random item of the round again. {@code POST}; RACE_DIRECTOR, REFEREE or ADMIN; 409 if not random. */
    @Audited("audit_log")
    @PostMapping("/rounds/{roundId}/items/{itemId}/redraw")
    @RaceControlStaff
    public List<PickDto> redraw(@PathVariable Long roundId, @PathVariable Long itemId) {
        picks.redraw(CurrentOfficial.actor(), roundId, itemId);
        return picks(roundId);
    }

    /** Picks one more driver by hand. {@code POST}; RACE_DIRECTOR, REFEREE or ADMIN; 409 if not valid. */
    @Audited("audit_log")
    @PostMapping("/rounds/{roundId}/items/{itemId}/picks")
    @RaceControlStaff
    public List<PickDto> addPick(@PathVariable Long roundId, @PathVariable Long itemId,
                                 @Valid @RequestBody AddPickRequest request) {
        picks.add(CurrentOfficial.actor(), roundId, itemId, request.entryId());
        return picks(roundId);
    }
}
