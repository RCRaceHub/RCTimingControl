package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.api.auth.AuthResponse;
import dev.monkeypatch.rctiming.api.auth.LoginRequest;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The read endpoints that give a client the numbers a new format, a new span and the round generator start from. */
class DefaultsEndpointsIT extends AbstractIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    TestHttp restTemplate;
    @Autowired
    UserRepository userRepository;
    @Autowired
    PasswordEncoder passwordEncoder;

    private HttpHeaders headers;

    @BeforeEach
    void setUp() {
        String email = "admin-defaults-" + UUID.randomUUID() + "@test.com";
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("adminPass123"));
        user.setFirstName("Admin");
        user.setLastName("Defaults");
        user.setRoles(Set.of(Role.ADMIN));
        Instant now = Instant.now();
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userRepository.save(user);
        AuthResponse login = restTemplate.postForEntity("/api/v1/auth/login",
                new LoginRequest(email, "adminPass123"), AuthResponse.class).getBody();
        headers = new HttpHeaders();
        headers.setBearerAuth(login.accessToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
    }

    private ResponseEntity<String> get(String url) {
        return restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    @Test
    void formatDefaultsGiveOneConfigPerTypeThatCanBeSavedAsItIs() throws Exception {
        ResponseEntity<String> response = get("/api/v1/admin/formats/defaults");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        JsonNode configs = JSON.readTree(response.getBody());
        assertThat(configs).hasSize(4);
        for (JsonNode config : configs) {
            var created = restTemplate.exchange("/api/v1/admin/formats", HttpMethod.POST,
                    new HttpEntity<>(Map.of("name", "Default " + config.get("type").asString(), "config",
                            JSON.convertValue(config, Map.class)), headers), String.class);
            assertThat(created.getStatusCode().value()).as(config.toString() + " -> " + created.getBody())
                    .isEqualTo(201);
        }
    }

    @Test
    void daySpanDefaultsListEverySpanTypeWithItsWindow() throws Exception {
        JsonNode body = JSON.readTree(get("/api/v1/admin/day-plan-defaults").getBody());

        assertThat(body.get("gapSeconds").asInt()).isEqualTo(120);
        assertThat(body.get("spans")).hasSize(6);
        assertThat(body.get("spans").get(2).get("type").asString()).isEqualTo("QUALIFYING");
        assertThat(body.get("spans").get(2).get("windowMinutes").asInt()).isEqualTo(120);
    }

    @Test
    void roundDefaultsForAnEventWithNoClassesAreTheStandardOnes() throws Exception {
        ResponseEntity<String> created = restTemplate.exchange("/api/v1/admin/events", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Defaults meeting", "eventDate", "2026-08-01"), headers),
                String.class);
        long id = JSON.readTree(created.getBody()).get("id").asLong();

        JsonNode body = JSON.readTree(get("/api/v1/admin/events/" + id + "/round-defaults").getBody());

        assertThat(body.get("practiceRoundsCount").asInt()).isEqualTo(2);
        assertThat(body.get("qualifyingRoundsCount").asInt()).isEqualTo(3);
        assertThat(body.get("maxCarsPerHeat").asInt()).isEqualTo(10);
        assertThat(body.get("minCarsPerHeat").asInt()).isEqualTo(2);
        assertThat(body.get("classes")).isEmpty();
    }

    @Test
    void roundDefaultsForAnUnknownEventAre404() {
        assertThat(get("/api/v1/admin/events/999999/round-defaults").getStatusCode().value()).isEqualTo(404);
    }
}
