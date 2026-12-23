package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.domain.event.EventStatus;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The anonymous entries list with {@code rctiming.public-api.anonymous-transponders} switched on: numbers
 * appear, all of them and as they stand after a swap, except for a driver whose name is restricted.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
@TestPropertySource(properties = "rctiming.public-api.anonymous-transponders=true")
class PublicEntriesTranspondersOnIT extends AbstractEntriesIT {

    private Map get(long eventId) {
        ResponseEntity<Map> response = http.getForEntity("/api/v1/public/events/" + eventId + "/entries", Map.class);
        return response.getBody();
    }

    @Test
    void listsEveryNumberOnAnEntry() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        Map heat = race(get(m.eventId()), m.heat());

        assertThat((List<String>) entryOf(heat, m.annEntry()).get("transponders")).containsExactly("1111111", "2222222");
        assertThat((List<String>) entryOf(heat, m.bobEntry()).get("transponders"))
                .containsExactly("4444444", "5555555", "6666666", "7777777");
    }

    @Test
    void aSwapOnTheDayShowsTheNewNumber() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        swapPrimary(m.annEntry(), "1010101");

        assertThat((List<String>) entryOf(race(get(m.eventId()), m.heat()), m.annEntry()).get("transponders"))
                .containsExactly("1010101", "2222222");
    }

    @Test
    void aRestrictedNameNeverHasNumbersOnTheAnonymousAddress() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        Map dee = entryOf(race(get(m.eventId()), m.heat()), m.deeEntry());

        assertThat(dee).containsEntry("driverName", "D. J.").doesNotContainKey("transponders");
        assertThat(dee.toString()).doesNotContain("9999999");
    }
}
