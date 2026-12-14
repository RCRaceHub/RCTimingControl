package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The club's spoken abbreviations (AUDIO-29): built-ins until saved, saving changes what is spoken, reset restores them. */
class AdminSpokenAbbreviationsControllerIT extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/admin/audio/abbreviations";

    @Autowired TestAuth auth;
    @Autowired TestHttp restTemplate;

    @Test
    void aSavedListIsSpokenAndResetBringsTheBuiltInsBack() {
        String director = auth.tokenFor(Set.of(Role.RACE_DIRECTOR));

        assertThat(exchange(HttpMethod.GET, director, null).getBody().size()).isEqualTo(SpokenAbbreviations.DEFAULTS.size());

        ResponseEntity<JsonNode> saved = exchange(HttpMethod.PUT, director,
                List.of(Map.of("written", "Mod", "spoken", "modified")));
        assertThat(saved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(SpokenAbbreviations.expand("2WD Mod")).isEqualTo("2WD modified");

        assertThat(exchange(HttpMethod.DELETE, director, null).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(SpokenAbbreviations.expand("2WD Mod")).isEqualTo("two wheel drive Mod");
    }

    @Test
    void aSpokenFormThatHoldsAnotherWrittenFormIsRefused() {
        String admin = auth.tokenFor(Set.of(Role.ADMIN));

        ResponseEntity<JsonNode> resp = exchange(HttpMethod.PUT, admin,
                List.of(Map.of("written", "DQ", "spoken", "DQ'd")));

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aRefereeCannotChangeTheList() {
        String referee = auth.tokenFor(Set.of(Role.REFEREE));

        assertThat(exchange(HttpMethod.PUT, referee, List.of()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private ResponseEntity<JsonNode> exchange(HttpMethod method, String token, Object body) {
        return restTemplate.exchange(URL, method, new HttpEntity<>(body, TestAuth.bearer(token)), JsonNode.class);
    }
}
