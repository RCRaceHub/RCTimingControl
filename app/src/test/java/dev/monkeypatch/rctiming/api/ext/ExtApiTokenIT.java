package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * API tokens (#750): an admin makes, lists and revokes them; a token signs a request in on {@code /api/ext/v1} and
 * nowhere else; an official's sign-in does not work there.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class ExtApiTokenIT extends AbstractIntegrationTest {

    private static final String ADMIN_URL = "/api/v1/admin/api-tokens";
    private static final String WHOAMI = "/api/ext/v1/whoami";

    @Autowired TestHttp http;
    @Autowired TestAuth auth;
    @Autowired JdbcTemplate jdbc;

    private String adminJwt;

    @BeforeEach
    void setUp() {
        adminJwt = auth.tokenFor(Role.ADMIN);
    }

    private Map<String, Object> create(String name, List<String> scopes, Instant expiresAt) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("name", name);
        body.put("scopes", scopes);
        body.put("expiresAt", expiresAt == null ? null : expiresAt.toString());
        ResponseEntity<Map> response = http.exchange(ADMIN_URL, HttpMethod.POST,
                new HttpEntity<>(body, TestAuth.bearer(adminJwt)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private ResponseEntity<Map> whoAmI(String bearer) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return http.exchange(WHOAMI, HttpMethod.GET, new HttpEntity<>(headers), Map.class);
    }

    @Test
    void aTokenIsShownOnceThenListedWithoutItsValue() {
        Map<String, Object> created = create("Club website", List.of("READ"), null);
        String value = (String) created.get("value");
        assertThat(value).startsWith("rct_").hasSizeGreaterThan(40);

        ResponseEntity<List> listed = http.exchange(ADMIN_URL, HttpMethod.GET,
                new HttpEntity<>(TestAuth.bearer(adminJwt)), List.class);
        assertThat(listed.getBody()).anySatisfy(t -> {
            Map token = (Map) t;
            assertThat(token.get("name")).isEqualTo("Club website");
            assertThat(token.get("prefix")).isEqualTo(value.substring(0, 12));
            assertThat(token).doesNotContainKey("value").doesNotContainKey("tokenHash");
        });
        assertThat(listed.getBody().toString()).doesNotContain(value);
    }

    @Test
    void aValidTokenSignsInOnTheExtPathAndNowhereElse() {
        String value = (String) create("Stats tool", List.of("READ", "SCREEN_MESSAGE"), null).get("value");

        ResponseEntity<Map> me = whoAmI(value);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(me.getBody().get("name")).isEqualTo("Stats tool");
        assertThat((List) me.getBody().get("scopes")).containsExactly("READ", "SCREEN_MESSAGE");

        // On any other path the token is just a bad bearer
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(value);
        assertThat(http.exchange(ADMIN_URL, HttpMethod.GET, new HttpEntity<>(headers), String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void noTokenAnUnknownTokenAndAnOfficialsSignInAreRefused() {
        assertThat(whoAmI(null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(whoAmI("rct_notarealtoken").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(whoAmI("not-a-token").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        // An admin's own sign-in is not an API token: it is not even read on this path
        assertThat(whoAmI(adminJwt).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aRevokedTokenStopsWorkingAtOnce() {
        Map<String, Object> created = create("Short lived", List.of("READ"), null);
        String value = (String) created.get("value");
        long id = ((Number) ((Map) created.get("token")).get("id")).longValue();
        assertThat(whoAmI(value).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(http.exchange(ADMIN_URL + "/" + id, HttpMethod.DELETE,
                new HttpEntity<>(TestAuth.bearer(adminJwt)), Void.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(whoAmI(value).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void onlyAnAdminManagesTokensAndBadRequestsAreRefused() {
        String director = auth.tokenFor(Role.RACE_DIRECTOR);
        assertThat(http.exchange(ADMIN_URL, HttpMethod.GET, new HttpEntity<>(TestAuth.bearer(director)),
                String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(http.exchange(ADMIN_URL, HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "x", "scopes", List.of("READ")), TestAuth.bearer(director)),
                String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        for (Map<String, Object> bad : List.of(
                Map.of("name", " ", "scopes", List.of("READ")),
                Map.of("name", "No scopes", "scopes", List.of()),
                Map.of("name", "Past", "scopes", List.of("READ"), "expiresAt", "2020-01-01T00:00:00Z"))) {
            assertThat(http.exchange(ADMIN_URL, HttpMethod.POST, new HttpEntity<>(bad, TestAuth.bearer(adminJwt)),
                    String.class).getStatusCode()).as(bad.toString()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        assertThat(http.exchange(ADMIN_URL + "/999999", HttpMethod.DELETE,
                new HttpEntity<>(TestAuth.bearer(adminJwt)), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private long idOf(Map<String, Object> created) {
        return ((Number) ((Map) created.get("token")).get("id")).longValue();
    }

    @Test
    void anExpiredTokenIsRefused() {
        Map<String, Object> created = create("Expires", List.of("READ"), Instant.now().plusSeconds(3600));
        String value = (String) created.get("value");
        assertThat(whoAmI(value).getStatusCode()).isEqualTo(HttpStatus.OK);

        long past = Instant.now().minusSeconds(60).toEpochMilli() * 1000;
        jdbc.update("UPDATE api_tokens SET expires_at = ? WHERE id = ?", past, idOf(created));

        assertThat(whoAmI(value).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aScopeThatNoLongerExistsGrantsNothingAndBreaksNothing() {
        Map<String, Object> created = create("Old scope", List.of("READ"), null);
        String value = (String) created.get("value");
        jdbc.update("UPDATE api_tokens SET scopes = 'READ,RETIRED' WHERE id = ?", idOf(created));

        ResponseEntity<Map> me = whoAmI(value);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List) me.getBody().get("scopes")).containsExactly("READ");
        // And the admin list still loads
        assertThat(http.exchange(ADMIN_URL, HttpMethod.GET, new HttpEntity<>(TestAuth.bearer(adminJwt)), List.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aNullScopeIsRefusedNotStoredAsNoScopes() {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("name", "Null scope");
        body.put("scopes", java.util.Collections.singletonList(null));
        assertThat(http.exchange(ADMIN_URL, HttpMethod.POST, new HttpEntity<>(body, TestAuth.bearer(adminJwt)),
                String.class).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void useIsRecordedAndAValidTokenOnAnUnknownExtPathIsStillRefused() {
        Map<String, Object> created = create("Used", List.of("READ"), null);
        String value = (String) created.get("value");
        assertThat(jdbc.queryForObject("SELECT last_used_at FROM api_tokens WHERE id = ?", Long.class,
                idOf(created))).isNull();

        whoAmI(value);

        assertThat(jdbc.queryForObject("SELECT last_used_at FROM api_tokens WHERE id = ?", Long.class,
                idOf(created))).isNotNull();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(value);
        // The path rule asks for the API token authority, so an address nothing serves is 404, not open to anyone
        assertThat(http.exchange("/api/ext/v1/not-a-thing", HttpMethod.GET, new HttpEntity<>(headers), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(http.exchange("/api/ext/other", HttpMethod.GET, new HttpEntity<>(headers), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
