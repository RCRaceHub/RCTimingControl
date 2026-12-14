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
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A token that goes over its requests for the minute is told to wait (429); another token is not affected. */
@SuppressWarnings({"unchecked", "rawtypes"})
@TestPropertySource(properties = "rctiming.public-api.token-requests-per-minute=3")
class ExtRateLimitIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;
    @Autowired TestAuth auth;

    private String token(String admin) {
        ResponseEntity<Map> created = http.exchange("/api/v1/admin/api-tokens", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Limited", "scopes", List.of("READ")), TestAuth.bearer(admin)),
                Map.class);
        return (String) created.getBody().get("value");
    }

    private ResponseEntity<String> get(String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearer);
        return http.exchange("/api/ext/v1/events", HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    @Test
    void aTokenOverItsLimitGets429WithRetryAfterAndAnotherTokenDoesNot() {
        String admin = auth.tokenFor(Role.ADMIN);
        String busy = token(admin);
        String quiet = token(admin);

        ResponseEntity<String> first = get(busy);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getHeaders().getFirst("X-RateLimit-Limit")).isEqualTo("3");
        assertThat(first.getHeaders().getFirst("X-RateLimit-Remaining")).isEqualTo("2");
        get(busy);
        get(busy);

        ResponseEntity<String> refused = get(busy);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(Long.parseLong(refused.getHeaders().getFirst("Retry-After"))).isBetween(1L, 60L);
        assertThat(get(quiet).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
