package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.screens.FakeScreen;
import org.jooq.DSLContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.monkeypatch.rctiming.jooq.generated.tables.EventClasses.EVENT_CLASSES;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two actions of {@code /api/ext/v1} (#750): a screen message or banner needs {@code SCREEN_MESSAGE}, an
 * announcement needs {@code AUDIO_ANNOUNCE}, each is audited as the token, and actions have a tighter rate limit.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
@TestPropertySource(properties = "rctiming.public-api.token-actions-per-minute=4")
class ExtActionsIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;
    @Autowired TestAuth auth;
    @Autowired JdbcTemplate jdbc;
    @Autowired EventRepository events;
    @Autowired RacingClassRepository classes;
    @Autowired RoundRepository rounds;
    @Autowired RaceRepository races;
    @Autowired DSLContext dsl;

    private String admin;
    private FakeScreen screen;
    private long screenId;

    @BeforeEach
    void setUp() {
        admin = auth.tokenFor(Role.ADMIN);
        screen = new FakeScreen("it-ext-" + UUID.randomUUID().toString().substring(0, 8), null);
        ResponseEntity<Map> added = http.exchange("/api/v1/admin/screens", HttpMethod.POST,
                new HttpEntity<>(Map.of("host", "127.0.0.1", "port", screen.port()), TestAuth.bearer(admin)), Map.class);
        screenId = ((Number) added.getBody().get("id")).longValue();
    }

    @AfterEach
    void tearDown() {
        screen.close();
        jdbc.update("delete from display_screens where screen_id like 'it-ext-%'");
    }

    private String token(String... scopes) {
        ResponseEntity<Map> created = http.exchange("/api/v1/admin/api-tokens", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Actions " + UUID.randomUUID(), "scopes", List.of(scopes)),
                        TestAuth.bearer(admin)), Map.class);
        return (String) created.getBody().get("value");
    }

    private ResponseEntity<String> post(String path, Object body, String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearer);
        return http.exchange("/api/ext/v1" + path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    @Test
    void aScreenTokenPutsUpAndClearsAMessageAndTheAuditNamesTheToken() {
        String bearer = token("SCREEN_MESSAGE");

        ResponseEntity<String> sent = post("/screens/message",
                Map.of("screenIds", List.of(screenId), "title", "Heat delayed", "text", "Back at 2pm"), bearer);

        assertThat(sent.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sent.getBody()).contains("\"ok\":true");
        assertThat(screen.message()).contains("\"title\":\"Heat delayed\"");
        assertThat(jdbc.queryForList("select * from audit_log where action = 'SCREENS_MESSAGE_SENT' "
                + "and actor_label like 'system:api-token:Actions%'")).isNotEmpty();

        assertThat(post("/screens/message/clear", Map.of("screenIds", List.of(screenId)), bearer).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(screen.message()).isNull();
    }

    @Test
    void aBannerIsPutUpAndTakenDownAndTheScreensAreListed() {
        String bearer = token("SCREEN_MESSAGE");

        assertThat(post("/screens/banner", Map.of("screenIds", List.of(screenId), "text", "Café open"), bearer)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(screen.banner()).contains("Café open");
        assertThat(post("/screens/banner/clear", Map.of("screenIds", List.of(screenId)), bearer).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearer);
        ResponseEntity<String> listed = http.exchange("/api/ext/v1/screens", HttpMethod.GET, new HttpEntity<>(headers),
                String.class);
        assertThat(listed.getBody()).contains("\"id\":" + screenId).doesNotContain("apiToken").doesNotContain("host");
    }

    @Test
    void theActionsNeedTheirOwnScope() {
        String reader = token("READ");
        String screens = token("SCREEN_MESSAGE");
        String audio = token("AUDIO_ANNOUNCE");
        Map<String, Object> message = Map.of("screenIds", List.of(screenId), "title", "x", "text", "y");
        Map<String, Object> announcement = Map.of("raceId", 1, "text", "Hello");

        assertThat(post("/screens/message", message, reader).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post("/screens/message", message, audio).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post("/announcements", announcement, reader).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post("/announcements", announcement, screens).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(screen.message()).isNull();
    }

    /** A pending race in a new meeting. */
    private long aRace() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Ext actions " + UUID.randomUUID());
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setStatus(EventStatus.IN_PROGRESS);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        Long eventId = events.save(event).getId();
        RacingClass racingClass = new RacingClass();
        racingClass.setName("EA-" + UUID.randomUUID());
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        Long classId = classes.save(racingClass).getId();
        Long eventClassId = dsl.transactionResult(tx -> tx.dsl().insertInto(EVENT_CLASSES)
                .set(EVENT_CLASSES.EVENT_ID, eventId)
                .set(EVENT_CLASSES.RACING_CLASS_ID, classId)
                .set(EVENT_CLASSES.CONFIG_SNAPSHOT, "{\"type\":\"TIMED\"}")
                .returning(EVENT_CLASSES.ID).fetchOne().get(EVENT_CLASSES.ID));
        Round round = new Round();
        round.setEventId(eventId);
        round.setType(RoundType.QUALIFIER);
        round.setRoundNumber(1);
        round.setSequenceInEvent(1);
        round.setCreatedAt(now);
        round.setUpdatedAt(now);
        round = rounds.save(round);
        Race race = new Race();
        race.setRoundId(round.getId());
        race.setEventClassId(eventClassId);
        race.setHeatNumber(1);
        race.setSequenceInRound(1);
        race.setStartType(StartType.GRID);
        race.setStatus(RaceStatus.PENDING);
        race.setCreatedAt(now);
        race.setUpdatedAt(now);
        return races.save(race).getId();
    }

    @Test
    void anAnnouncementIsAcceptedSentAndAuditedAsTheToken() {
        long raceId = aRace();
        String bearer = token("AUDIO_ANNOUNCE");

        ResponseEntity<Map> sent = http.exchange("/api/ext/v1/announcements", HttpMethod.POST,
                new HttpEntity<>(Map.of("raceId", raceId, "text", "Lunch is ready"), bearerHeaders(bearer)), Map.class);

        assertThat(sent.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(sent.getBody().get("id")).isNotNull();
        assertThat(jdbc.queryForList("select summary, actor_label from audit_log where action = 'AUDIO_ANNOUNCED' "
                + "and race_id = ?", raceId)).singleElement().satisfies(row -> {
            assertThat((String) row.get("summary")).contains("Lunch is ready");
            assertThat((String) row.get("actor_label")).startsWith("system:api-token:Actions");
        });
    }

    private static HttpHeaders bearerHeaders(String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearer);
        return headers;
    }

    @Test
    void anAnnouncementForAnUnknownRaceIsNotFoundAndBadTextIsRefused() {
        String bearer = token("AUDIO_ANNOUNCE");

        assertThat(post("/announcements", Map.of("raceId", 999999, "text", "Hello"), bearer).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post("/announcements", Map.of("raceId", 1, "text", " "), bearer).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(post("/announcements", Map.of("raceId", 1, "text", "x".repeat(201)), bearer).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void actionsAreLimitedMoreTightlyThanReads() {
        String bearer = token("SCREEN_MESSAGE", "READ");
        Map<String, Object> clear = Map.of("screenIds", List.of(screenId));

        for (int i = 0; i < 4; i++) {
            assertThat(post("/screens/message/clear", clear, bearer).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        ResponseEntity<String> refused = post("/screens/message/clear", clear, bearer);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refused.getHeaders().getFirst("Retry-After")).isNotNull();

        // Reads are not held back by the action limit
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearer);
        assertThat(http.exchange("/api/ext/v1/screens", HttpMethod.GET, new HttpEntity<>(headers), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
