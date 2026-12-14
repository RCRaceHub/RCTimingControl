package dev.monkeypatch.rctiming.api.openapi;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the outside-tool API description to {@code docs/openapi/ext.json}, so a change to a public endpoint or DTO
 * shows up in review as a change to the contract (#1050). To accept a deliberate change, run the test with
 * {@code -Dopenapi.update=true} and commit the rewritten file.
 */
class ExtOpenApiContractIT extends AbstractIntegrationTest {

    private static final Path SNAPSHOT = Path.of("..", "docs", "openapi", "ext.json");

    private static final JsonMapper SORTED = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    @Autowired
    TestHttp http;

    @Test
    void extDocumentIsServedAndListsOnlyExtEndpoints() throws IOException {
        ResponseEntity<String> resp = http.getForEntity("/api/v1/openapi/ext", String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode doc = SORTED.readTree(resp.getBody());
        assertThat(doc.get("paths").propertyNames()).isNotEmpty().allMatch(p -> p.startsWith("/api/ext/v1/"));
        assertThat(doc.get("components").get("securitySchemes").has("apiToken")).isTrue();
        List<String> ids = new ArrayList<>();
        doc.get("paths").properties().forEach(path -> path.getValue().properties()
                .forEach(op -> ids.add(op.getValue().get("operationId").asString())));
        Set<String> seen = new HashSet<>();
        assertThat(ids).as("a generated client names its methods from these").allMatch(seen::add);
    }

    @Test
    void extDocumentMatchesTheCommittedContract() throws IOException {
        @SuppressWarnings("unchecked")
        Map<String, Object> doc = SORTED.readValue(
                http.getForEntity("/api/v1/openapi/ext", String.class).getBody(), Map.class);
        String live = SORTED.writeValueAsString(doc) + "\n";
        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, live);
        }
        assertThat(live)
                .as("the outside-tool API changed: review it, then rerun with -Dopenapi.update=true to update docs/openapi/ext.json")
                .isEqualTo(Files.readString(SNAPSHOT));
    }
}
