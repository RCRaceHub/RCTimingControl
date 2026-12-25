package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.PlaceOutlookDto;
import dev.monkeypatch.rctiming.query.prediction.PlaceOutlookQuery;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The place outlook (#553): {@code GET /api/v1/race-control/event-classes/{eventClassId}/outlook}, where each driver
 * of a low-points class is heading while qualifying runs. Read only, officials only (RACE_DIRECTOR, REFEREE or
 * ADMIN); 404 for an unknown event class. Answers {@code available: false} for a class not ranked by low points.
 */
@RestController
@RequestMapping("/api/v1/race-control/event-classes/{eventClassId}/outlook")
@RaceControlStaff
public class PlaceOutlookController {

    private final PlaceOutlookQuery outlook;

    public PlaceOutlookController(PlaceOutlookQuery outlook) {
        this.outlook = outlook;
    }

    /** The class's outlook. */
    @GetMapping
    public PlaceOutlookDto get(@PathVariable long eventClassId) {
        return PlaceOutlookDto.from(outlook.outlookFor(eventClassId));
    }
}
