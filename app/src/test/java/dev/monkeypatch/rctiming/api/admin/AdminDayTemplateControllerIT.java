package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.api.auth.AuthResponse;
import dev.monkeypatch.rctiming.api.auth.LoginRequest;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanSpec;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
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

/** The day template API: who may read, save, apply and delete, and the round trip (#871). */
class AdminDayTemplateControllerIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/admin/day-templates";

    @Autowired TestHttp restTemplate;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired EventRepository eventRepository;
    @Autowired DayPlanService plans;

    @Test
    void aDirectorSavesListsAppliesAndOnlyAnAdminDeletes() {
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));
        String admin = loginAs(Set.of(Role.ADMIN));
        Long source = eventWithPlan();
        Long target = newEvent();
        String name = "Club day " + UUID.randomUUID();

        ResponseEntity<JsonNode> saved = send(director, HttpMethod.POST, URL,
                Map.of("eventId", source, "name", name, "description", "Usual day"));
        assertThat(saved.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long id = saved.getBody().get("id").asLong();
        assertThat(saved.getBody().get("spanCount").asInt()).isEqualTo(1);

        ResponseEntity<JsonNode> list = send(director, HttpMethod.GET, URL, null);
        assertThat(list.getBody().toString()).contains(name);
        assertThat(list.getBody().get(0).get("body").isNull()).isTrue();

        ResponseEntity<JsonNode> applied = send(director, HttpMethod.POST, URL + "/" + id + "/apply",
                Map.of("eventId", target));
        assertThat(applied.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(applied.getBody().get("dayCount").asInt()).isEqualTo(1);

        assertThat(send(director, HttpMethod.DELETE, URL + "/" + id, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(send(admin, HttpMethod.DELETE, URL + "/" + id, null).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(send(admin, HttpMethod.GET, URL + "/" + id, null).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void aRefereeCanReadButNotSaveAndADuplicateNameIsAConflict() {
        String referee = loginAs(Set.of(Role.REFEREE));
        String director = loginAs(Set.of(Role.RACE_DIRECTOR));
        Long source = eventWithPlan();
        String name = "Dup " + UUID.randomUUID();

        assertThat(send(referee, HttpMethod.GET, URL, null).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(send(referee, HttpMethod.POST, URL, Map.of("eventId", source, "name", name)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(send(director, HttpMethod.POST, URL, Map.of("eventId", source, "name", name)).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(send(director, HttpMethod.POST, URL, Map.of("eventId", source, "name", name)).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(send(director, HttpMethod.POST, URL, Map.of("eventId", newEvent(), "name", "X" + name))
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anonymousCallersAreRefused() {
        ResponseEntity<JsonNode> resp = restTemplate.exchange(URL, HttpMethod.GET, HttpEntity.EMPTY, JsonNode.class);

        assertThat(resp.getStatusCode().value()).isIn(401, 403);
    }

    private Long eventWithPlan() {
        Long event = newEvent();
        plans.replace(event, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of()))))));
        return event;
    }

    private Long newEvent() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Template API " + UUID.randomUUID().toString().substring(0, 8));
        event.setEventDate(LocalDate.of(2026, 11, 29));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return eventRepository.save(event).getId();
    }

    private ResponseEntity<JsonNode> send(String token, HttpMethod method, String url, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(url, method, new HttpEntity<>(body, h), JsonNode.class);
    }

    private String loginAs(Set<Role> roles) {
        String email = "daytemplate-" + UUID.randomUUID() + "@test.com";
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
