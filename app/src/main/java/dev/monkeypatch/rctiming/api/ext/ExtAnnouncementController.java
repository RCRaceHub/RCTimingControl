package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.api.ext.dto.ExtAnnouncementDto;
import dev.monkeypatch.rctiming.api.ext.dto.ExtAnnouncementRequest;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.infrastructure.audio.ExternalAnnouncementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The {@code AUDIO_ANNOUNCE} scope of the outside-tool API (#750): have a race's announcer say a line. 202 because the
 * words are sent to the announcer's browser, which may not be open. {@code SecurityConfig} requires the scope.
 */
@RestController
@RequestMapping("/api/ext/v1/announcements")
public class ExtAnnouncementController {

    private final ExternalAnnouncementService announcements;

    public ExtAnnouncementController(ExternalAnnouncementService announcements) {
        this.announcements = announcements;
    }

    /** Sends the words to the race's announcer. 400 for empty or over-long text; 404 for an unknown race. */
    @Audited("audit_log")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ExtAnnouncementDto announce(@RequestBody @Valid ExtAnnouncementRequest request,
                                       Authentication authentication) {
        String id = announcements.announce(ExtActor.of(authentication), request.raceId(), request.text());
        return new ExtAnnouncementDto(id, request.raceId());
    }
}
