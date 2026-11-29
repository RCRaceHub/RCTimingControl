package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.api.auth.AuthResponse;
import dev.monkeypatch.rctiming.api.auth.LoginRequest;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The day plan API: any official reads, a director saves, a referee cannot, and bad plans are 400 (#873). */
class DayPlanControllerIT extends AbstractIntegrationTest {

    @Autowired TestHttp restTemplate;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired EventRepository eventRepository;

    @Test
    void aDirectorSavesAPlanAndAnyOfficialReadsItBackWithWhatIsMissing() {
        String url = url(newEvent());
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));
        String referee = loginAs(Set.of(Role.REFEREE));
        Map<String, Object> body = Map.of("days", List.of(Map.of("startMinute", 540, "spans", List.of(
                Map.of("type", "QUALIFYING", "windowMinutes", 120, "gapSeconds", 120, "interlaced", true,
                        "autoAdvance", true, "countEarlierDays", false, "groups", List.of())))));

        assertThat(exchange(url, HttpMethod.PUT, director, body).getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode plan = exchange(url, HttpMethod.GET, referee, null).getBody();
        assertThat(plan.get("days").get(0).get("spans").get(0).get("type").stringValue()).isEqualTo("QUALIFYING");
        assertThat(plan.get("problems").get(0).stringValue()).isEqualTo("The plan has no finals span");
    }

    @Test
    void aRefereeCannotSaveAndABadSpanTypeIsRefused() {
        String url = url(newEvent());
        String referee = loginAs(Set.of(Role.REFEREE));
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));
        Map<String, Object> bad = Map.of("days", List.of(Map.of("startMinute", 540, "spans", List.of(
                Map.of("type", "NOPE", "windowMinutes", 10, "gapSeconds", 0)))));

        assertThat(exchange(url, HttpMethod.PUT, referee, Map.of("days", List.of())).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        ResponseEntity<JsonNode> refused = exchange(url, HttpMethod.PUT, director, bad);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(refused.getBody().get("detail").stringValue()).isEqualTo("Unknown span type: NOPE");
    }

    @Test
    void generatingNeedsTheSwitchOnADirectorAndAPlanWithDrivers() {
        String url = url(newEvent()) + "/generate";
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));
        String referee = loginAs(Set.of(Role.REFEREE));
        String admin = loginAs(Set.of(Role.ADMIN));
        Map<String, Object> body = Map.of("maxCarsPerHeat", 10);

        assertThat(exchange(url, HttpMethod.POST, director, body).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exchange(url, HttpMethod.POST, referee, body).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        exchange("/api/v1/admin/experimental", HttpMethod.PUT, admin, Map.of("dayPlanner", true));
        try {
            ResponseEntity<JsonNode> noPlan = exchange(url, HttpMethod.POST, director, body);
            assertThat(noPlan.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(noPlan.getBody().get("detail").stringValue()).contains("no day plan");
            assertThat(exchange(url, HttpMethod.POST, director, Map.of("maxCarsPerHeat", 0)).getStatusCode())
                    .isEqualTo(HttpStatus.BAD_REQUEST);
        } finally {
            exchange("/api/v1/admin/experimental", HttpMethod.PUT, admin, Map.of("dayPlanner", false));
        }
    }

    @Test
    void aMissingEventIs404() {
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));

        assertThat(exchange(url(Long.MAX_VALUE), HttpMethod.GET, director, null).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static String url(Long eventId) {
        return "/api/v1/admin/events/" + eventId + "/day-plan";
    }

    private Long newEvent() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Plan API " + UUID.randomUUID().toString().substring(0, 8));
        event.setEventDate(LocalDate.of(2026, 11, 29));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return eventRepository.save(event).getId();
    }

    private ResponseEntity<JsonNode> exchange(String url, HttpMethod method, String token, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(url, method, new HttpEntity<>(body, h), JsonNode.class);
    }

    private String loginAs(Set<Role> roles) {
        String email = "dayplan-" + UUID.randomUUID() + "@test.com";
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
