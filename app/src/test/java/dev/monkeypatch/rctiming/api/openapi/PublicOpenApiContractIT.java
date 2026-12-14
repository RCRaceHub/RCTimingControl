package dev.monkeypatch.rctiming.api.openapi;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.api.auth.AuthResponse;
import dev.monkeypatch.rctiming.api.auth.LoginRequest;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the anonymous API description to {@code docs/openapi/public.json}, so a change to a public endpoint or DTO
 * shows up in review as a change to the contract (#1050). To accept a deliberate change, run the test with
 * {@code -Dopenapi.update=true} and commit the rewritten file.
 */
class PublicOpenApiContractIT extends AbstractIntegrationTest {

    private static final Path SNAPSHOT = Path.of("..", "docs", "openapi", "public.json");

    private static final JsonMapper SORTED = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    @Autowired
    TestHttp http;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void publicDocumentIsServedWithoutSigningIn() {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/openapi/public", String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).contains("\"openapi\"").contains("/api/v1/events");
    }

    @Test
    void officialDocumentNeedsASignIn() {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/openapi/official", String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void publicDocumentListsOnlyAnonymousEndpoints() throws IOException {
        JsonNode paths = SORTED.readTree(http.getForEntity("/api/v1/openapi/public", String.class).getBody()).get("paths");
        paths.propertyNames().forEach(path -> assertThat(path).doesNotContain("/admin/").doesNotContain("/race-control/"));
        paths.properties().forEach(path -> assertThat(path.getValue().propertyNames())
                .as("%s is anonymous, so read-only", path.getKey()).containsOnly("get"));
    }

    @Test
    void publicDocumentHasUniqueOperationIdsAndNoAuthScheme() throws IOException {
        JsonNode doc = SORTED.readTree(http.getForEntity("/api/v1/openapi/public", String.class).getBody());
        List<String> ids = new ArrayList<>();
        doc.get("paths").properties().forEach(path -> path.getValue().properties()
                .forEach(op -> ids.add(op.getValue().get("operationId").asString())));
        Set<String> seen = new HashSet<>();
        assertThat(ids).as("a generated client names its methods from these").allMatch(seen::add);
        assertThat(doc.get("components").has("securitySchemes")).as("nothing public asks for a sign-in").isFalse();
        assertThat(doc.get("servers").get(0).get("url").asString()).isEqualTo("/");
    }

    @Test
    void publicDocumentMatchesTheCommittedContract() throws IOException {
        // Read as maps, so the keys are written in order and a reordering by springdoc is not a contract change.
        @SuppressWarnings("unchecked")
        Map<String, Object> doc = SORTED.readValue(
                http.getForEntity("/api/v1/openapi/public", String.class).getBody(), Map.class);
        String live = SORTED.writeValueAsString(doc) + "\n";
        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, live);
        }
        assertThat(live)
                .as("the public API changed: review it, then rerun with -Dopenapi.update=true to update docs/openapi/public.json")
                .isEqualTo(Files.readString(SNAPSHOT));
    }

    @Test
    void officialDocumentListsTheOfficialEndpointsWithUniqueOperationIds() throws IOException {
        ResponseEntity<String> resp = http.exchange("/api/v1/openapi/official", HttpMethod.GET,
                new HttpEntity<>(TestAuth.bearer(adminToken())), String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode doc = SORTED.readTree(resp.getBody());
        assertThat(doc.get("paths").propertyNames()).anyMatch(p -> p.startsWith("/api/v1/admin/"))
                .noneMatch(p -> p.equals("/api/v1/events") || p.startsWith("/api/v1/results/"));
        assertThat(doc.get("components").get("securitySchemes").has("bearerAuth")).isTrue();

        List<String> ids = new ArrayList<>();
        doc.get("paths").properties().forEach(path -> path.getValue().properties()
                .forEach(op -> ids.add(op.getValue().get("operationId").asString())));
        Set<String> seen = new HashSet<>();
        assertThat(ids).as("a generated client names its methods from these").allMatch(seen::add);
    }

    private String adminToken() {
        String email = "openapi-" + UUID.randomUUID() + "@test.com";
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("pass12345"));
        user.setFirstName("Open");
        user.setLastName("Api");
        user.setRoles(Set.of(Role.ADMIN));
        users.save(user);
        ResponseEntity<AuthResponse> login = http.postForEntity("/api/v1/auth/login",
                new LoginRequest(email, "pass12345"), AuthResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        return login.getBody().accessToken();
    }
}
