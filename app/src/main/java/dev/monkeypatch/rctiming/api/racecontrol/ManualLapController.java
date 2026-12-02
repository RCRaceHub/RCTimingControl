package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.ManualPassingRequest;
import dev.monkeypatch.rctiming.api.racecontrol.dto.ManualTapDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.racecontrol.ManualLapService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Hand lap counting for the tap page (#956). Race director and admin only. Thin: the counting is
 * {@link ManualLapService}.
 */
@RestController
@RequestMapping("/api/v1/race-control/race/{raceId}")
@DirectorOrAdmin
public class ManualLapController {

    private final ManualLapService manualLapService;

    public ManualLapController(ManualLapService manualLapService) {
        this.manualLapService = manualLapService;
    }

    /**
     * Counts a lap for a car by hand. {@code POST /manual-passing}; 200 with what became of the tap (a tap just after
     * the car's decoder passing is answered {@code DUPLICATE} and changes nothing), 404 if the race or car is not
     * found, 409 if the race is not running.
     */
    @Audited("audit_log")
    @PostMapping("/manual-passing")
    public ManualTapDto count(@PathVariable long raceId, @Valid @RequestBody ManualPassingRequest req) {
        return ManualTapDto.from(manualLapService.count(raceId, req.entryId(), CurrentOfficial.id()));
    }

    /**
     * Takes back the latest counted tap. {@code POST /manual-passing/undo?tapId=N}; with {@code tapId} it takes back
     * only that tap, so a repeated request cannot take back a second lap. 409 if there is none to take back, the car
     * has moved on from it, or the race has finished.
     */
    @Audited("audit_log")
    @PostMapping("/manual-passing/undo")
    public ManualTapDto undo(@PathVariable long raceId, @RequestParam(required = false) Long tapId) {
        return ManualTapDto.from(manualLapService.undo(raceId, tapId, CurrentOfficial.id()));
    }

    /** The taps made in the race so far, newest last. {@code GET /manual-passings}. */
    @GetMapping("/manual-passings")
    public List<ManualTapDto> taps(@PathVariable long raceId) {
        return manualLapService.taps(raceId).stream().map(ManualTapDto::from).toList();
    }
}
