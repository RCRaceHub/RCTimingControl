package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshot;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.monkeypatch.rctiming.jooq.generated.tables.EventClasses.EVENT_CLASSES;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The public data API (#1051) over HTTP with no sign-in: what it lists, that a draft meeting does not exist to it,
 * and that it only reads.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class PublicDataControllerIT extends AbstractIntegrationTest {

    @Autowired TestHttp http;
    @Autowired EventRepository events;
    @Autowired RacingClassRepository classes;
    @Autowired RoundRepository rounds;
    @Autowired RaceRepository races;
    @Autowired ResultSnapshotRepository snapshots;
    @Autowired DSLContext dsl;

    /** A meeting with one finished qualifying heat and its stored result. */
    private record Meeting(long eventId, long raceId) {}

    private Meeting meeting(EventStatus status) {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Public API " + status + " " + UUID.randomUUID());
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setStatus(status);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        event = events.save(event);

        RacingClass racingClass = new RacingClass();
        racingClass.setName("PD-" + UUID.randomUUID());
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        Long racingClassId = classes.save(racingClass).getId();
        Long eventId = event.getId();
        Long eventClassId = dsl.transactionResult(tx -> tx.dsl().insertInto(EVENT_CLASSES)
                .set(EVENT_CLASSES.EVENT_ID, eventId)
                .set(EVENT_CLASSES.RACING_CLASS_ID, racingClassId)
                .set(EVENT_CLASSES.CONFIG_SNAPSHOT, "{\"type\":\"TIMED\"}")
                .returning(EVENT_CLASSES.ID).fetchOne().get(EVENT_CLASSES.ID));

        Round round = new Round();
        round.setEventId(eventId);
        round.setType(RoundType.QUALIFIER);
        round.setRoundNumber(1);
        round.setSequenceInEvent(1);
        round.setCreatedAt(now);
        round.setUpdatedAt(now);
        round = rounds.save(round);

        Race race = new Race();
        race.setRoundId(round.getId());
        race.setEventClassId(eventClassId);
        race.setHeatNumber(1);
        race.setSequenceInRound(1);
        race.setStartType(StartType.GRID);
        race.setStatus(RaceStatus.FINISHED);
        race.setCreatedAt(now);
        race.setUpdatedAt(now);
        race.setFinishedAt(now);
        race = races.save(race);

        ResultSnapshot snapshot = new ResultSnapshot();
        snapshot.setRaceId(race.getId());
        snapshot.setPositionsJson("[]");
        snapshot.setLapHistoryJson("[]");
        snapshot.setFinishedAt(now);
        snapshot.setCreatedAt(now);
        snapshots.save(snapshot);
        return new Meeting(eventId, race.getId());
    }

    private ResponseEntity<String> get(String path) {
        return http.getForEntity("/api/v1/public" + path, String.class);
    }

    @Test
    void aMeetingInProgressIsListedWithItsRacesResultsAndTables() {
        Meeting m = meeting(EventStatus.IN_PROGRESS);

        List<Map> listed = http.getForEntity("/api/v1/public/events", List.class).getBody();
        assertThat(listed).anySatisfy(e -> {
            assertThat(((Number) e.get("id")).longValue()).isEqualTo(m.eventId());
            assertThat(e.get("status")).isEqualTo("IN_PROGRESS");
        });

        assertThat(get("/events/" + m.eventId()).getStatusCode()).isEqualTo(HttpStatus.OK);

        List<Map> raceList = http.getForEntity("/api/v1/public/events/" + m.eventId() + "/races", List.class).getBody();
        assertThat(raceList).singleElement().satisfies(r -> {
            assertThat(((Number) r.get("raceId")).longValue()).isEqualTo(m.raceId());
            assertThat(r.get("status")).isEqualTo("FINISHED");
        });

        Map race = http.getForEntity("/api/v1/public/races/" + m.raceId(), Map.class).getBody();
        assertThat(race.get("roundType")).isEqualTo("QUALIFIER");

        Map results = http.getForEntity("/api/v1/public/races/" + m.raceId() + "/results", Map.class).getBody();
        assertThat(((Number) results.get("raceId")).longValue()).isEqualTo(m.raceId());
        assertThat(results).containsKeys("positions", "lapHistory");

        assertThat(http.getForEntity("/api/v1/public/races/" + m.raceId() + "/live", List.class).getBody()).isEmpty();

        Map qualifying = http.getForEntity("/api/v1/public/events/" + m.eventId() + "/qualifying", Map.class).getBody();
        assertThat(((Number) qualifying.get("eventId")).longValue()).isEqualTo(m.eventId());
    }

    @Test
    void aCompletedMeetingStaysReadableAfterTheDay() {
        Meeting m = meeting(EventStatus.COMPLETED);

        assertThat(get("/events/" + m.eventId()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/races/" + m.raceId() + "/results").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aDraftMeetingDoesNotExistToThePublicDataApi() {
        Meeting m = meeting(EventStatus.DRAFT);

        List<Map> listed = http.getForEntity("/api/v1/public/events", List.class).getBody();
        assertThat(listed).noneSatisfy(e -> assertThat(((Number) e.get("id")).longValue()).isEqualTo(m.eventId()));

        for (String path : List.of("/events/" + m.eventId(), "/events/" + m.eventId() + "/races",
                "/events/" + m.eventId() + "/qualifying", "/races/" + m.raceId(),
                "/races/" + m.raceId() + "/results", "/races/" + m.raceId() + "/live")) {
            assertThat(get(path).getStatusCode()).as(path).isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void unknownIdsAreNotFound() {
        for (String path : List.of("/events/999999999", "/events/999999999/races", "/races/999999999",
                "/races/999999999/results", "/championships/999999999", "/championships/999999999/standings")) {
            assertThat(get(path).getStatusCode()).as(path).isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void theApiOnlyReads() {
        ResponseEntity<String> post = http.postForEntity("/api/v1/public/events", Map.of(), String.class);
        assertThat(post.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
