package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.domain.event.EventStatus;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /api/v1/public/events/{id}/entries} with the club's setting at its default, off: who is in each
 * race, and no transponder numbers anywhere in the answer.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class PublicEntriesIT extends AbstractEntriesIT {

    private ResponseEntity<Map> get(long eventId) {
        return http.getForEntity("/api/v1/public/events/" + eventId + "/entries", Map.class);
    }

    @Test
    void listsUnfinishedRacesInRunOrderWithPublicNamesAndNoTransponders() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);

        ResponseEntity<Map> response = get(m.eventId());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map> listed = (List<Map>) response.getBody().get("races");
        assertThat(listed).extracting(r -> ((Number) r.get("raceId")).longValue())
                .containsExactly(m.heat(), m.classTwoHeat(), m.bFinal(), m.aFinal());
        Map heat = race(response.getBody(), m.heat());
        assertThat((List<Map>) heat.get("entries")).extracting(e -> e.get("driverName").toString().substring(0, 3))
                .containsExactly("Ann", "Bob", "D. ");
        assertThat(entryOf(heat, m.deeEntry())).containsEntry("driverName", "D. J.").containsEntry("carNumber", "4");
        // Off means the field is absent, not an empty list
        assertThat(response.getBody().toString()).doesNotContain("transponders");
        assertThat(http.getForEntity("/api/v1/public/events/" + m.eventId() + "/entries", String.class).getBody())
                .doesNotContain("1111111", "4444444", "transponders");
    }

    @Test
    void aWithdrawnEntryKeepsItsSlotSoTheEntriesAfterItAreNotRenumbered() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        Map heat = race(get(m.eventId()).getBody(), m.heat());

        // Ann, Bob, the withdrawn Carl, then Dee: Dee is third in the list but was called fourth
        assertThat(entryOf(heat, m.annEntry())).containsEntry("gridSlot", 0);
        assertThat(entryOf(heat, m.bobEntry())).containsEntry("gridSlot", 1);
        assertThat(entryOf(heat, m.deeEntry())).containsEntry("gridSlot", 3);
    }

    @Test
    void aWithdrawnEntryIsLeftOut() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);

        assertThat(entryOf(race(get(m.eventId()).getBody(), m.heat()), m.carlEntry())).isNull();
    }

    @Test
    void aDriverInTwoClassesAppearsOnceInEachRaceUnderTheirOwnEntry() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        Map body = get(m.eventId()).getBody();

        assertThat(entryOf(race(body, m.heat()), m.annEntry())).containsEntry("driverName", ((Map) entryOf(
                race(body, m.classTwoHeat()), m.annSecondEntry())).get("driverName"));
        assertThat(entryOf(race(body, m.heat()), m.annSecondEntry())).isNull();
    }

    @Test
    void placesStillToBeFilledAreFlaggedUntilTheLowerFinalHasFinished() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);

        Map before = get(m.eventId()).getBody();
        assertThat(race(before, m.aFinal())).containsEntry("entriesFinal", false);
        assertThat(race(before, m.bFinal())).containsEntry("entriesFinal", true);
        assertThat(race(before, m.heat())).containsEntry("entriesFinal", true);

        finish(m.bFinal());

        Map after = get(m.eventId()).getBody();
        assertThat(race(after, m.aFinal())).containsEntry("entriesFinal", true);
        assertThat(race(after, m.bFinal())).isNull();
    }

    @Test
    void limitKeepsOnlyTheFirstRacesInRunOrderAndRefusesZero() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);
        String path = "/api/v1/public/events/" + m.eventId() + "/entries?limit=2";

        List<Map> listed = (List<Map>) http.getForEntity(path, Map.class).getBody().get("races");

        assertThat(listed).extracting(r -> ((Number) r.get("raceId")).longValue())
                .containsExactly(m.heat(), m.classTwoHeat());
        assertThat(http.getForEntity("/api/v1/public/events/" + m.eventId() + "/entries?limit=0", String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aDraftMeetingAnswersNotFound() {
        assertThat(get(meeting(EventStatus.DRAFT).eventId()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get(987_654_321L).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
