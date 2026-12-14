package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.api.ext.dto.ExtScreenBannerRequest;
import dev.monkeypatch.rctiming.api.ext.dto.ExtScreenDto;
import dev.monkeypatch.rctiming.api.ext.dto.ExtScreenIdsRequest;
import dev.monkeypatch.rctiming.api.ext.dto.ExtScreenMessageRequest;
import dev.monkeypatch.rctiming.api.ext.dto.ExtScreenResultDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.screens.ScreenActionResult;
import dev.monkeypatch.rctiming.screens.ScreenMessageService;
import dev.monkeypatch.rctiming.screens.ScreenService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The {@code SCREEN_MESSAGE} scope of the outside-tool API (#750): put a message or a banner on the display screens
 * and take it down, through the same {@link ScreenMessageService} the race director's screen uses. {@code SecurityConfig}
 * requires the scope on every address here. Each send and clear is audited as the token. A send to several screens
 * answers 200 with one result per screen, failures included. Nothing else about a screen (playlists, settings, its
 * address) is reachable.
 */
@RestController
@RequestMapping("/api/ext/v1/screens")
public class ExtScreenController {

    private final ScreenService screens;
    private final ScreenMessageService messages;

    public ExtScreenController(ScreenService screens, ScreenMessageService messages) {
        this.screens = screens;
        this.messages = messages;
    }

    /** The known screens, by name. */
    @GetMapping
    public List<ExtScreenDto> screens() {
        return screens.screens().stream().map(ExtScreenDto::from).toList();
    }

    /** Puts a full-screen message on screens. 400 for a bad message; 404 for an unknown screen. */
    @Audited("audit_log")
    @PostMapping("/message")
    public List<ExtScreenResultDto> sendMessage(@RequestBody @Valid ExtScreenMessageRequest request,
                                                Authentication authentication) {
        return results(messages.sendMessage(ExtActor.of(authentication), request.screenIds(), request.message()));
    }

    /** Takes the message down on screens. 404 for an unknown screen. */
    @Audited("audit_log")
    @PostMapping("/message/clear")
    public List<ExtScreenResultDto> clearMessage(@RequestBody @Valid ExtScreenIdsRequest request,
                                                 Authentication authentication) {
        return results(messages.clearMessage(ExtActor.of(authentication), request.screenIds()));
    }

    /** Puts a banner on screens. 400 for a bad banner; 404 for an unknown screen. */
    @Audited("audit_log")
    @PostMapping("/banner")
    public List<ExtScreenResultDto> sendBanner(@RequestBody @Valid ExtScreenBannerRequest request,
                                               Authentication authentication) {
        return results(messages.sendBanner(ExtActor.of(authentication), request.screenIds(), request.banner()));
    }

    /** Takes the banner down on screens. 404 for an unknown screen. */
    @Audited("audit_log")
    @PostMapping("/banner/clear")
    public List<ExtScreenResultDto> clearBanner(@RequestBody @Valid ExtScreenIdsRequest request,
                                                Authentication authentication) {
        return results(messages.clearBanner(ExtActor.of(authentication), request.screenIds()));
    }

    private static List<ExtScreenResultDto> results(List<ScreenActionResult> results) {
        return results.stream().map(ExtScreenResultDto::from).toList();
    }
}
