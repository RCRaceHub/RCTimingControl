package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.api.pub.dto.PublicExperimentsDto;
import dev.monkeypatch.rctiming.experimental.ExperimentalFeature;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * Which experimental switches are on, for the spectator pages, which have no signed-in official to read them (the
 * official's own read is {@code /api/v1/admin/experimental}). It lists only the keys that are on and nothing else
 * about the settings, so there is nothing to protect. Open to anyone; read only.
 */
@RestController
@RequestMapping("/api/v1/public/experimental")
public class PublicExperimentsController {

    /** The switches a spectator page reads. Staff-only switches are never listed, so a spectator learns nothing about them. */
    private static final Set<String> PUBLIC_KEYS = Set.of("phoneNav", "findMyName", "scheduleToday", "landingChooser",
            "driverVoice", "overlayClock", "publicPractice");

    private final ExperimentalSettingsService settings;

    public PublicExperimentsController(ExperimentalSettingsService settings) {
        this.settings = settings;
    }

    /** The spectator keys switched on. {@code GET}; answers 200 with an empty list when none is. */
    @GetMapping
    public PublicExperimentsDto on() {
        return new PublicExperimentsDto(settings.features().stream()
                .map(ExperimentalFeature::key).filter(PUBLIC_KEYS::contains).filter(settings::isOn).toList());
    }
}
