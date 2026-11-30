package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.api.auth.AuthResponse;
import dev.monkeypatch.rctiming.api.auth.LoginRequest;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The experimental feature switches: any official reads the list of features in test, only an admin changes it, and a change is audited (#886). */
class AdminExperimentalControllerIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/admin/experimental";

    @Autowired TestHttp restTemplate;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void anAdminSavesAndAnyOfficialSeesAnEmptyListWhileNothingIsInTest() {
        String admin = loginAs(Set.of(Role.ADMIN));
        String referee = loginAs(Set.of(Role.REFEREE));

        // A switch for a feature that is not in test is dropped, so a stale one cannot linger
        assertThat(put(admin, Map.of("dayPlanner", true)).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<JsonNode> seen = get(referee);
        assertThat(seen.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(seen.getBody().get("features")).isEmpty();
    }

    @Test
    void aRaceDirectorCannotChangeTheSwitches() {
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));

        assertThat(put(director, Map.of()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void anonymousCallersAreRefused() {
        ResponseEntity<JsonNode> resp = restTemplate.exchange(URL, HttpMethod.GET, HttpEntity.EMPTY, JsonNode.class);

        assertThat(resp.getStatusCode().value()).isIn(401, 403);
    }

    private ResponseEntity<JsonNode> get(String token) {
        return restTemplate.exchange(URL, HttpMethod.GET, new HttpEntity<>(headers(token)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> put(String token, Map<String, Boolean> enabled) {
        return restTemplate.exchange(URL, HttpMethod.PUT,
                new HttpEntity<>(Map.of("enabled", enabled), headers(token)), JsonNode.class);
    }

    private HttpHeaders headers(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private String loginAs(Set<Role> roles) {
        String email = "experimental-" + UUID.randomUUID() + "@test.com";
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("pass12345"));
        user.setFirstName("Staff");
        user.setLastName("User");
        user.setRoles(roles);
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        var login = restTemplate.postForEntity("/api/v1/auth/login", new LoginRequest(email, "pass12345"), AuthResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        return login.getBody().accessToken();
    }
}
