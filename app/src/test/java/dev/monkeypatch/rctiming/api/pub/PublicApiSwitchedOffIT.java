package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.config.PublicApiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The public data API switch (#1051): off means 404 under its path, while the older public endpoints still work. */
@TestPropertySource(properties = "rctiming.public-api.enabled=false")
class PublicApiSwitchedOffIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;

    @Test
    void everyAddressUnderThePublicPathIsNotFoundWhileSwitchedOff() {
        // The detail is the interceptor's own; an id that does not exist would give a different one
        for (String path : new String[]{"/events", "/events/1", "/events/1/entries", "/races/1/results", "/championships/1/standings",
                "/nothing-here"}) {
            ResponseEntity<String> response = http.getForEntity("/api/v1/public" + path, String.class);
            assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getHeaders().getContentType()).as(path)
                    .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
            assertThat(response.getBody()).as(path).contains("The public data API is switched off");
        }
    }

    @Test
    void theOlderPublicEndpointsAreNotAffected() {
        assertThat(http.getForEntity("/api/v1/events", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void theSwitchIsOffUnlessTheClubTurnsItOn() {
        assertThat(bind(Map.of()).enabled()).isFalse();
        assertThat(bind(Map.of("rctiming.public-api.enabled", "true")).enabled()).isTrue();
    }

    @Test
    void theDockerEnvironmentNameSwitchesItOn() {
        var environment = new SystemEnvironmentPropertySource("systemEnvironment", Map.of("RCTIMING_PUBLICAPI_ENABLED", "true"));
        PublicApiProperties bound = new Binder(ConfigurationPropertySources.from(environment))
                .bindOrCreate("rctiming.public-api", PublicApiProperties.class);
        assertThat(bound.enabled()).isTrue();
    }

    private static PublicApiProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source))
                .bindOrCreate("rctiming.public-api", PublicApiProperties.class);
    }
}
