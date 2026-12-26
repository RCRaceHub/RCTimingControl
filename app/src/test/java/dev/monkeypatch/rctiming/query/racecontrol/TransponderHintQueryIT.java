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

/** A number's earlier uses are found on any of an entry's four numbers and on practice namings (#836). */
class TransponderHintQueryIT extends AbstractIntegrationTest {

    @Autowired TransponderHintQuery query;
    @Autowired JdbcTemplate jdbc;

    private String number;
    private long oldEventId;
    private long newEventId;
    private long competitorId;
    private long sessionId;

    @BeforeEach
    void setUp() {
        String run = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        number = "H" + run;
        oldEventId = event("Hint old " + run, "2026-05-01");
        newEventId = event("Hint new " + run, "2026-09-01");
        competitorId = jdbc.queryForObject(
                "insert into competitors (display_name) values (?) returning id", Long.class, "Hint Driver " + run);
        sessionId = jdbc.queryForObject(
                "insert into practice_sessions (name) values (?) returning id", Long.class, "Hint practice " + run);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from practice_drivers where practice_session_id = ?", sessionId);
        jdbc.update("delete from practice_sessions where id = ?", sessionId);
        jdbc.update("delete from entries where competitor_id = ?", competitorId);
        jdbc.update("delete from competitors where id = ?", competitorId);
        jdbc.update("delete from events where id in (?, ?)", oldEventId, newEventId);
    }

    @Test
    void anEntryIsFoundByAnyOfItsFourNumbersNewestEventFirst() {
        jdbc.update("""
                insert into entries (event_id, transponder_number, status, competitor_id)
                values (?, 'X1', 'CONFIRMED', ?)""", oldEventId, competitorId);
        jdbc.update("""
                insert into entries (event_id, transponder_number, status, competitor_id)
                values (?, 'X2', 'CONFIRMED', ?)""", newEventId, competitorId);
        jdbc.update("""
                insert into entry_transponders (entry_id, position, transponder_number)
                select id, 3, ? from entries where transponder_number = 'X1' and event_id = ?""", number, oldEventId);
        jdbc.update("""
                insert into entry_transponders (entry_id, position, transponder_number)
                select id, 4, ? from entries where transponder_number = 'X2' and event_id = ?""", number, newEventId);

        List<TransponderUseDto> uses = query.usesOf(number);

        assertThat(uses).hasSize(2);
        assertThat(uses.get(0).eventName()).startsWith("Hint new");
        assertThat(uses.get(0).date()).isEqualTo("2026-09-01");
        assertThat(uses.get(0).competitorId()).isEqualTo(competitorId);
        assertThat(uses.get(0).practice()).isFalse();
        assertThat(uses.get(1).eventName()).startsWith("Hint old");
    }

    @Test
    void aPracticeNamingIsFoundAfterTheEntries() {
        jdbc.update("""
                insert into entries (event_id, transponder_number, status, competitor_id)
                values (?, ?, 'WITHDRAWN', ?)""", oldEventId, number, competitorId);
        jdbc.update("""
                insert into practice_drivers (practice_session_id, transponder_number, competitor_id)
                values (?, ?, ?)""", sessionId, number, competitorId);

        List<TransponderUseDto> uses = query.usesOf(number);

        assertThat(uses).extracting(TransponderUseDto::practice).containsExactly(false, true);
        assertThat(uses.get(1).eventName()).startsWith("Hint practice");
    }

    @Test
    void aNumberNobodyUsedHasNoUses() {
        assertThat(query.usesOf(number)).isEmpty();
    }

    private long event(String name, String date) {
        return jdbc.queryForObject("""
                insert into events (name, event_date, status)
                values (?, ?, 'COMPLETED') returning id""", Long.class, name, date);
    }
}
