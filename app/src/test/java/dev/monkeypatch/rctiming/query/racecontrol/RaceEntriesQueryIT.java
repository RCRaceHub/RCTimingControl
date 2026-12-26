package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** The heat organiser reads a heat's grid with each driver's locks and latest earlier result in the class. */
class RaceEntriesQueryIT extends AbstractIntegrationTest {

    @Autowired RaceEntriesQuery query;
    @Autowired JdbcTemplate jdbc;

    private long eventId;
    private long eventClassId;
    private long competitorId;
    private long otherCompetitorId;
    private long entryId;
    private long otherEntryId;
    private long q1Heat;
    private long q2Heat;

    @BeforeEach
    void setUp() {
        String run = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        eventId = jdbc.queryForObject("""
                insert into events (name, event_date, status)
                values (?, '2026-10-18', 'IN_PROGRESS') returning id""", Long.class, "Grid " + run);
        long racingClassId = jdbc.queryForObject("insert into racing_classes (name) values (?) returning id",
                Long.class, "Grid Buggy " + run);
        eventClassId = jdbc.queryForObject("""
                insert into event_classes (event_id, racing_class_id, config_snapshot)
                values (?, ?, '{"type":"TIMED","durationMinutes":5}') returning id""",
                Long.class, eventId, racingClassId);
        competitorId = jdbc.queryForObject("insert into competitors (display_name) values (?) returning id",
                Long.class, "Grace Hopper " + run);
        otherCompetitorId = jdbc.queryForObject("insert into competitors (display_name) values (?) returning id",
                Long.class, "Alan Turing " + run);
        entryId = entry(competitorId, "91" + run);
        otherEntryId = entry(otherCompetitorId, "92" + run);
        jdbc.update("insert into entry_transponders (entry_id, position, transponder_number) values (?, 2, '4242')",
                otherEntryId);
        q1Heat = race(round(1), 1, 1);
        q2Heat = race(round(2), 1, 2);
        jdbc.update("insert into race_entries (race_id, entry_id, grid_position, car_number) values (?, ?, 1, 1)",
                q1Heat, entryId);
        jdbc.update("insert into race_entries (race_id, entry_id, grid_position, car_number, locked) "
                + "values (?, ?, 1, 1, 1)", q2Heat, entryId);
        jdbc.update("insert into race_entries (race_id, entry_id, grid_position, car_number) values (?, ?, 2, 2)",
                q2Heat, otherEntryId);
        jdbc.update("""
                insert into result_snapshots (race_id, finished_at, positions_json, lap_history_json)
                values (?, 1760000000000000, ?, '[]')""", q1Heat, """
                [{"position":3,"entryId":%d,"driverName":"Grace","carNumber":"1","lapsCompleted":10,
                  "totalTimeMs":300000,"bestLapMs":14203,"dnf":false,"dns":false}]""".formatted(entryId));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from result_snapshots where race_id in "
                + "(select id from races where round_id in (select id from rounds where event_id = ?))", eventId);
        jdbc.update("delete from race_entries where race_id in "
                + "(select id from races where round_id in (select id from rounds where event_id = ?))", eventId);
        jdbc.update("delete from races where round_id in (select id from rounds where event_id = ?)", eventId);
        jdbc.update("delete from rounds where event_id = ?", eventId);
        jdbc.update("delete from entries where event_id = ?", eventId);
        long racingClassId = jdbc.queryForObject(
                "select racing_class_id from event_classes where id = ?", Long.class, eventClassId);
        jdbc.update("delete from event_classes where event_id = ?", eventId);
        jdbc.update("delete from racing_classes where id = ?", racingClassId);
        jdbc.update("delete from competitors where id in (?, ?)", competitorId, otherCompetitorId);
        jdbc.update("delete from events where id = ?", eventId);
    }

    @Test
    void aDriverCarriesTheirLockAndTheirLatestEarlierResultInTheClass() {
        List<RaceEntryDto> grid = query.findForRace(q2Heat);

        assertThat(grid).extracting(RaceEntryDto::entryId).containsExactly(entryId, otherEntryId);
        RaceEntryDto driver = grid.get(0);
        assertThat(driver.locked()).isTrue();
        assertThat(driver.transponders()).hasSize(1);
        assertThat(driver.previousLabel()).isEqualTo("Q1");
        assertThat(driver.previousPosition()).isEqualTo(3);
        assertThat(driver.previousBestLapMs()).isEqualTo(14203L);
        RaceEntryDto other = grid.get(1);
        assertThat(other.locked()).isFalse();
        assertThat(other.transponders()).hasSize(2).endsWith("4242");
        assertThat(other.previousLabel()).isNull();
        assertThat(other.previousPosition()).isNull();
    }

    @Test
    void theFirstRoundHasNoEarlierResult() {
        assertThat(query.findForRace(q1Heat)).singleElement()
                .satisfies(d -> assertThat(d.previousLabel()).isNull());
    }

    private long entry(long competitor, String transponder) {
        return jdbc.queryForObject("""
                insert into entries (competitor_id, event_id, event_class_id, transponder_number, status)
                values (?, ?, ?, ?, 'CONFIRMED') returning id""",
                Long.class, competitor, eventId, eventClassId, transponder);
    }

    private long round(int number) {
        return jdbc.queryForObject("""
                insert into rounds (event_id, type, round_number, sequence_in_event)
                values (?, 'QUALIFIER', ?, ?) returning id""", Long.class, eventId, number, number);
    }

    private long race(long roundId, int heat, int sequence) {
        return jdbc.queryForObject("""
                insert into races (round_id, event_class_id, heat_number, sequence_in_round, start_type, status)
                values (?, ?, ?, ?, 'STAGGER', 'PENDING') returning id""",
                Long.class, roundId, eventClassId, heat, sequence);
    }
}
