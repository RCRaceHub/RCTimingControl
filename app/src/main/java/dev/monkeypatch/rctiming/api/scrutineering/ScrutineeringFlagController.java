package dev.monkeypatch.rctiming.api.scrutineering;

import dev.monkeypatch.rctiming.api.scrutineering.dto.FlagNoteRequest;
import dev.monkeypatch.rctiming.api.scrutineering.dto.ScrutineeringFlagDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringFlagService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import dev.monkeypatch.rctiming.security.ScrutineerOrAdmin;
import dev.monkeypatch.rctiming.security.ScrutineeringStaff;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Scrutineering flags (#1161), under {@code /api/v1/scrutineering}: a failed post-race check waits here for a
 * referee or the race director to confirm (which voids the result) or dismiss; a recheck is raised by a referee or
 * the race director and cleared by a scrutineer. Reading is open to every scrutineering role. Each action is
 * audited, and the service answers 404 for an unknown flag or entry and 409 for a flag in the wrong state.
 */
@RestController
@RequestMapping("/api/v1/scrutineering")
@ScrutineeringStaff
public class ScrutineeringFlagController {

    private final ScrutineeringFlagService flags;

    public ScrutineeringFlagController(ScrutineeringFlagService flags) {
        this.flags = flags;
    }

    /** Every flag of the event, newest first. {@code GET}. */
    @GetMapping("/events/{eventId}/flags")
    public List<ScrutineeringFlagDto> flags(@PathVariable Long eventId) {
        return flags.flagsOf(eventId).stream().map(ScrutineeringFlagDto::from).toList();
    }

    /** Flags an entry for a recheck; a heat on the grid with the car in it is held. {@code POST}; RACE_DIRECTOR, REFEREE or ADMIN. */
    @Audited("audit_log")
    @PostMapping("/entries/{entryId}/recheck")
    @RaceControlStaff
    @ResponseStatus(HttpStatus.CREATED)
    public ScrutineeringFlagDto raiseRecheck(@PathVariable Long entryId,
                                             @Valid @RequestBody(required = false) FlagNoteRequest request) {
        return ScrutineeringFlagDto.from(flags.view(flags.raiseRecheck(CurrentOfficial.actor(), entryId,
                request == null ? null : request.note())));
    }

    /** Confirms a failed post-race check, which voids the result in that race. {@code POST}; RACE_DIRECTOR, REFEREE or ADMIN. */
    @Audited("audit_log")
    @PostMapping("/flags/{flagId}/confirm")
    @RaceControlStaff
    public ScrutineeringFlagDto confirm(@PathVariable Long flagId,
                                        @Valid @RequestBody(required = false) FlagNoteRequest request) {
        return ScrutineeringFlagDto.from(flags.view(flags.confirm(CurrentOfficial.actor(), flagId,
                request == null ? null : request.note())));
    }

    /** Dismisses a flag, giving a voided result back. {@code POST}; RACE_DIRECTOR, REFEREE or ADMIN. */
    @Audited("audit_log")
    @PostMapping("/flags/{flagId}/dismiss")
    @RaceControlStaff
    public ScrutineeringFlagDto dismiss(@PathVariable Long flagId,
                                        @Valid @RequestBody(required = false) FlagNoteRequest request) {
        return ScrutineeringFlagDto.from(flags.view(flags.dismiss(CurrentOfficial.actor(), flagId,
                request == null ? null : request.note())));
    }

    /** Clears a recheck after the car was looked at again. {@code POST}; scrutineer or ADMIN. */
    @Audited("audit_log")
    @PostMapping("/flags/{flagId}/clear")
    @ScrutineerOrAdmin
    public ScrutineeringFlagDto clear(@PathVariable Long flagId,
                                      @Valid @RequestBody(required = false) FlagNoteRequest request) {
        return ScrutineeringFlagDto.from(flags.view(flags.clear(CurrentOfficial.actor(), flagId,
                request == null ? null : request.note())));
    }
}
