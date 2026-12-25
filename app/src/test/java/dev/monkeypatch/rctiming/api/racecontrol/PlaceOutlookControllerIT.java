package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The place outlook endpoint is for race control staff only, and answers 404 for an unknown event class. */
class PlaceOutlookControllerIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/race-control/event-classes/999999/outlook";

    @Autowired TestAuth auth;
    @Autowired TestHttp restTemplate;

    @Test
    void anonymousCallersAreRefused() {
        ResponseEntity<JsonNode> resp = restTemplate.exchange(URL, HttpMethod.GET, HttpEntity.EMPTY, JsonNode.class);

        assertThat(resp.getStatusCode().value()).isIn(401, 403);
    }

    @Test
    void anUnknownEventClassIsNotFoundForAnOfficial() {
        String token = auth.tokenFor(Set.of(Role.RACE_DIRECTOR));

        ResponseEntity<JsonNode> resp = restTemplate.exchange(URL, HttpMethod.GET,
                new HttpEntity<>(TestAuth.bearer(token)), JsonNode.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
