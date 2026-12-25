package dev.monkeypatch.rctiming.api.scrutineering;

import dev.monkeypatch.rctiming.api.scrutineering.dto.ItemStatusDto;
import dev.monkeypatch.rctiming.api.scrutineering.dto.RecordCheckRequest;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringCheckService;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringHoldService;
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

    public ScrutineeringController(ScrutineeringCheckService checks, ScrutineeringHoldService holds) {
        this.checks = checks;
        this.holds = holds;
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
    @PostMapping("/entries/{entryId}/checks")
    @ScrutineerOrAdmin
    @ResponseStatus(HttpStatus.CREATED)
    public List<ItemStatusDto> record(@PathVariable Long entryId, @Valid @RequestBody RecordCheckRequest request) {
        checks.record(CurrentOfficial.actor(), entryId, request.itemId(), request.raceId(), request.result(),
                request.postRace(), request.note());
        holds.releaseIfCleared(request.raceId());
        return status(entryId, request.raceId());
    }
}
