package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code GET /api/v1/boards/settings} is anonymous and carries the experiment switch the Live Race board draws by. */
@SuppressWarnings("rawtypes")
class BoardSettingsIT extends AbstractIntegrationTest {

    @Autowired TestHttp restTemplate;
    @Autowired ExperimentalSettingsService experiments;

    @AfterEach
    void switchOff() {
        experiments.save(Actor.system("test"), Map.of());
    }

    @Test
    void largeCarImagesAreOffUntilTheExperimentIsSwitchedOn() {
        assertThat(settings().get("scaleCarImages")).isEqualTo(false);

        experiments.save(Actor.system("test"), Map.of("liveCarImages", true));

        assertThat(settings().get("scaleCarImages")).isEqualTo(true);
    }

    private Map settings() {
        ResponseEntity<Map> resp = restTemplate.getForEntity("/api/v1/boards/settings", Map.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return resp.getBody();
    }
}
