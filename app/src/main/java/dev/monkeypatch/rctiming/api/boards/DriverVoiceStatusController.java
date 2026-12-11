package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.api.boards.dto.DriverVoiceStatusDto;
import dev.monkeypatch.rctiming.query.boards.DriverVoiceDriverDto;
import dev.monkeypatch.rctiming.query.boards.DriverVoiceDriversQuery;
import dev.monkeypatch.rctiming.timing.voice.DriverVoiceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * What the Listen page on a driver's phone reads (the driver voice experiment, #1007), under {@code /api/v1/boards}.
 * Public like the other boards: it holds names the boards already show and an on/off flag. Read only.
 */
@RestController
@RequestMapping("/api/v1/boards")
public class DriverVoiceStatusController {

    private final DriverVoiceService driverVoiceService;
    private final DriverVoiceDriversQuery driversQuery;

    public DriverVoiceStatusController(DriverVoiceService driverVoiceService, DriverVoiceDriversQuery driversQuery) {
        this.driverVoiceService = driverVoiceService;
        this.driversQuery = driversQuery;
    }

    /** Whether cues are on for a race. {@code GET}; 200 with {@code enabled}, false for voice off or an unknown race. */
    @GetMapping("/races/{raceId}/driver-voice")
    public DriverVoiceStatusDto status(@PathVariable long raceId) {
        return new DriverVoiceStatusDto(driverVoiceService.isEnabled(raceId));
    }

    /** The drivers to pick from at a meeting, by name. {@code GET}; 200, empty for an unknown meeting. */
    @GetMapping("/events/{eventId}/driver-voice/drivers")
    public List<DriverVoiceDriverDto> drivers(@PathVariable long eventId) {
        return driversQuery.drivers(eventId);
    }
}
