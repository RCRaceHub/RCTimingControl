package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The public data API switch (#1051): off means 404 under its path, while the older public endpoints still work. */
@TestPropertySource(properties = "rctiming.public-api.enabled=false")
class PublicApiSwitchedOffIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;

    @Test
    void everyAddressUnderThePublicPathIsNotFoundWhileSwitchedOff() {
        for (String path : new String[]{"/events", "/events/1", "/races/1/results", "/championships/1/standings"}) {
            assertThat(http.getForEntity("/api/v1/public" + path, String.class).getStatusCode())
                    .as(path).isEqualTo(HttpStatus.NOT_FOUND);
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

    private static PublicApiProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source))
                .bindOrCreate("rctiming.public-api", PublicApiProperties.class);
    }
}
