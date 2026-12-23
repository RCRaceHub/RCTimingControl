package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The {@code READ} scope of {@code /api/ext/v1} (#750): the public data under a token, the scope check, and that a
 * draft meeting stays hidden here as on the public API.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class ExtReadApiIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;
    @Autowired TestAuth auth;
    @Autowired EventRepository events;

    private String adminJwt;

    @BeforeEach
    void setUp() {
        adminJwt = auth.tokenFor(Role.ADMIN);
    }

    private String token(String... scopes) {
        ResponseEntity<Map> created = http.exchange("/api/v1/admin/api-tokens", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Read test " + UUID.randomUUID(), "scopes", List.of(scopes)),
                        TestAuth.bearer(adminJwt)), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return (String) created.getBody().get("value");
    }

    private ResponseEntity<String> get(String path, String bearer) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private long event(EventStatus status) {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Ext read " + status + " " + UUID.randomUUID());
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setStatus(status);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return events.save(event).getId();
    }

    @Test
    void aReadTokenGetsTheSameDataAsThePublicApi() {
        long open = event(EventStatus.COMPLETED);
        String read = token("READ");

        ResponseEntity<String> ext = get("/api/ext/v1/events", read);

        assertThat(ext.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ext.getBody()).isEqualTo(get("/api/v1/public/events", null).getBody()).contains("\"id\":" + open);
        assertThat(get("/api/ext/v1/events/" + open, read).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/api/ext/v1/events/" + open + "/races", read).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/api/ext/v1/events/" + open + "/qualifying", read).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aTokenWithoutReadIsForbiddenAndNoTokenIsUnauthorised() {
        long open = event(EventStatus.COMPLETED);
        String actionOnly = token("SCREEN_MESSAGE");

        assertThat(get("/api/ext/v1/events", actionOnly).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/api/ext/v1/events/" + open, actionOnly).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/api/ext/v1/events", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/api/ext/v1/events", adminJwt).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        // whoami asks for no particular scope
        assertThat(get("/api/ext/v1/whoami", actionOnly).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aDraftMeetingDoesNotExistToAReadToken() {
        long draft = event(EventStatus.DRAFT);
        String read = token("READ");

        assertThat(get("/api/ext/v1/events/" + draft, read).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/api/ext/v1/events", read).getBody()).doesNotContain("\"id\":" + draft);
        assertThat(get("/api/ext/v1/races/999999", read).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void theReadAddressesOnlyRead() {
        String read = token("READ");
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(read);
        ResponseEntity<String> post = http.exchange("/api/ext/v1/events", HttpMethod.POST,
                new HttpEntity<>(Map.of(), headers), String.class);
        assertThat(post.getStatusCode().value()).isIn(403, 405);
    }

    @Test
    void theScopeIsCheckedForEveryMethodAndEveryReadAddress() {
        long open = event(EventStatus.COMPLETED);
        String actionOnly = token("SCREEN_MESSAGE");
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(actionOnly);

        // HEAD is served by the GET handler, so it must not skip the scope check
        assertThat(http.exchange("/api/ext/v1/events/" + open, HttpMethod.HEAD, new HttpEntity<>(headers),
                String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        for (String path : List.of("/events/1/races", "/events/1/entries", "/events/1/qualifying", "/races/1", "/races/1/results",
                "/races/1/live", "/championships/1", "/championships/1/standings")) {
            assertThat(get("/api/ext/v1" + path, actionOnly).getStatusCode()).as(path).isEqualTo(HttpStatus.FORBIDDEN);
        }
    }

    @Test
    void aReadTokenCanReachEveryReadAddress() {
        String read = token("READ");
        for (String path : List.of("/events/999999/races", "/events/999999/entries", "/events/999999/qualifying", "/races/999999",
                "/races/999999/results", "/races/999999/live", "/championships/999999",
                "/championships/999999/standings")) {
            // Unknown ids, so 404: the point is that the scope check let it through
            assertThat(get("/api/ext/v1" + path, read).getStatusCode()).as(path).isEqualTo(HttpStatus.NOT_FOUND);
        }
    }
}
