package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The integration switch also covers {@code /api/ext/v1} (#750): off means 404 even for a valid token. */
@SuppressWarnings({"unchecked", "rawtypes"})
@TestPropertySource(properties = "rctiming.public-api.enabled=false")
class ExtApiSwitchedOffIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;
    @Autowired TestAuth auth;

    @Test
    void aValidTokenGetsNotFoundWhileSwitchedOffButAdminsCanStillMakeTokens() {
        String admin = auth.tokenFor(Role.ADMIN);
        ResponseEntity<Map> created = http.exchange("/api/v1/admin/api-tokens", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Prepared", "scopes", List.of("READ")), TestAuth.bearer(admin)),
                Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth((String) created.getBody().get("value"));
        for (String path : List.of("/api/ext/v1/whoami", "/api/ext/v1/events", "/api/ext/v1/anything")) {
            ResponseEntity<String> response = http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers),
                    String.class);
            assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).isTrue();
        }
        // Without any token it is 404 too: the path looks like it does not exist
        assertThat(http.getForEntity("/api/ext/v1/whoami", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
