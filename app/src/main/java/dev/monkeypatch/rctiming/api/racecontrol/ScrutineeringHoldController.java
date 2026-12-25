package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.ReleaseHoldRequest;
import dev.monkeypatch.rctiming.api.racecontrol.dto.ScrutineeringHoldDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringHoldService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The scrutineering hold of a race (#1156), under {@code /api/v1/race-control/races/{raceId}/scrutineering-hold}.
 * Any race control official can read it; holding and releasing are for RACE_DIRECTOR, REFEREE and ADMIN. Releasing with drivers unchecked is the audited override.
 */
@RestController
@RequestMapping("/api/v1/race-control/races/{raceId}/scrutineering-hold")
@RaceControlStaff
public class ScrutineeringHoldController {

    private final ScrutineeringHoldService holds;

    public ScrutineeringHoldController(ScrutineeringHoldService holds) {
        this.holds = holds;
    }

    /** Whether the race is held and who is unchecked. {@code GET}; 404 for an unknown race. */
    @GetMapping
    public ScrutineeringHoldDto get(@PathVariable long raceId) {
        return ScrutineeringHoldDto.from(holds.state(raceId));
    }

    /** Holds a race on the grid. {@code POST}; 409 if it is not on the grid or the event does not hold. */
    @Audited("audit_log")
    @PostMapping
    public ScrutineeringHoldDto hold(@PathVariable long raceId) {
        holds.hold(CurrentOfficial.actor(), raceId);
        return ScrutineeringHoldDto.from(holds.state(raceId));
    }

    /**
     * Releases the hold. {@code DELETE}; 409 without a reason while drivers are unchecked.
     */
    @Audited("audit_log")
    @DeleteMapping
    public ScrutineeringHoldDto release(@PathVariable long raceId, @Valid @RequestBody(required = false) ReleaseHoldRequest request) {
        holds.release(CurrentOfficial.actor(), raceId, request == null ? null : request.reason());
        return ScrutineeringHoldDto.from(holds.state(raceId));
    }
}
