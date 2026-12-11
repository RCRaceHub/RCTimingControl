package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.api.boards.dto.DriverVoiceStatusDto;
import dev.monkeypatch.rctiming.timing.voice.DriverVoiceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Whether spoken driver cues are on for a race, for the Listen page on a driver's phone (#1007). Public like the
 * other boards: it says nothing but on or off. Read only.
 */
@RestController
@RequestMapping("/api/v1/boards/races/{raceId}/driver-voice")
public class DriverVoiceStatusController {

    private final DriverVoiceService driverVoiceService;

    public DriverVoiceStatusController(DriverVoiceService driverVoiceService) {
        this.driverVoiceService = driverVoiceService;
    }

    /** {@code GET}; 200 with {@code enabled}, false for a race with voice off or an unknown race. */
    @GetMapping
    public DriverVoiceStatusDto status(@PathVariable long raceId) {
        return new DriverVoiceStatusDto(driverVoiceService.isEnabled(raceId));
    }
}
