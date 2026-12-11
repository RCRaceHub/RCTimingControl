package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.boards.dto.DriverVoiceStatusDto;
import dev.monkeypatch.rctiming.api.racecontrol.dto.DriverVoiceRequest;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import dev.monkeypatch.rctiming.timing.voice.DriverVoiceService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The race director's off switch for the driver voice experiment on one race (#1007), under
 * {@code /api/v1/race-control/race/{raceId}/driver-voice}. ADMIN or RACE_DIRECTOR. The state is kept in memory, so a
 * restart turns voice back on.
 */
@RestController
@RequestMapping("/api/v1/race-control/race/{raceId}/driver-voice")
@DirectorOrAdmin
public class DriverVoiceController {

    private final DriverVoiceService driverVoiceService;

    public DriverVoiceController(DriverVoiceService driverVoiceService) {
        this.driverVoiceService = driverVoiceService;
    }

    /**
     * Turns spoken cues on or off for the race. {@code PUT}; 200 with the new state; 404 if the race does not exist.
     */
    @PutMapping
    public DriverVoiceStatusDto set(@PathVariable long raceId, @RequestBody @Valid DriverVoiceRequest request) {
        driverVoiceService.setRaceEnabled(raceId, Boolean.TRUE.equals(request.enabled()));
        return new DriverVoiceStatusDto(driverVoiceService.isEnabled(raceId));
    }
}
