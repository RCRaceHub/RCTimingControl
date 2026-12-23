package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.api.pub.AbstractEntriesIT;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /api/ext/v1/events/{id}/entries}: a {@code READ} token always sees every transponder number,
 * whatever the anonymous setting says and whether or not the name is restricted; other callers do not.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class ExtEntriesIT extends AbstractEntriesIT {

    @Autowired TestAuth auth;

    private String token(String... scopes) {
        ResponseEntity<Map> created = http.exchange("/api/v1/admin/api-tokens", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Entries " + UUID.randomUUID(), "scopes", List.of(scopes)),
                        TestAuth.bearer(auth.tokenFor(Role.ADMIN))), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return (String) created.getBody().get("value");
    }

    private <T> ResponseEntity<T> get(long eventId, String bearer, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return http.exchange("/api/ext/v1/events/" + eventId + "/entries", HttpMethod.GET, new HttpEntity<>(headers),
                type);
    }

    @Test
    void aReadTokenGetsEveryNumberEvenForARestrictedNameAndAfterASwap() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        swapPrimary(m.annEntry(), "1010101");

        ResponseEntity<Map> response = get(m.eventId(), token("READ"), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map heat = race(response.getBody(), m.heat());
        assertThat((List<String>) entryOf(heat, m.annEntry()).get("transponders")).containsExactly("1010101", "2222222");
        assertThat((List<String>) entryOf(heat, m.bobEntry()).get("transponders"))
                .containsExactly("4444444", "5555555", "6666666", "7777777");
        // The name is still the public form; only the numbers differ from the anonymous answer
        assertThat(entryOf(heat, m.deeEntry())).containsEntry("driverName", "D. J.")
                .containsEntry("transponders", List.of("9999999"));
        assertThat(entryOf(heat, m.carlEntry())).isNull();
        assertThat(race(response.getBody(), m.aFinal())).containsEntry("entriesFinal", false);
    }

    @Test
    void aTokenWithoutReadIsForbiddenAndNoTokenIsUnauthorised() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);

        assertThat(get(m.eventId(), token("SCREEN_MESSAGE"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(m.eventId(), null, String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aDraftMeetingAnswersNotFound() {
        assertThat(get(meeting(EventStatus.DRAFT).eventId(), token("READ"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
