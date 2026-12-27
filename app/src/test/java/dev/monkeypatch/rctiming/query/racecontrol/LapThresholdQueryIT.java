package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which minimum lap applies: the class's limit, then the track default, then the club's (#1193). Rolled back, so the
 * club profile other tests share is left alone.
 */
@Transactional
class LapThresholdQueryIT extends AbstractIntegrationTest {

    @Autowired LapThresholdQuery query;
    @Autowired JdbcTemplate jdbc;

    @Test
    void theClassLimitWinsThenTheTrackDefaultThenTheClub() {
        clubMinimum(5_000);
        long track = insert("insert into tracks (name) values ('Min lap track') returning id");
        long racingClass = insert("insert into racing_classes (name) values ('Min lap class') returning id");
        Fixture race = race(track, racingClass);

        assertThat(query.minimumLapsForRace(race.raceId())).containsEntry(race.entryId(), 5_000L);

        jdbc.update("insert into track_lap_thresholds (track_id, min_lap_ms) values (?, 8000)", track);
        assertThat(query.minimumLapsForRace(race.raceId())).containsEntry(race.entryId(), 8_000L);

        jdbc.update("insert into track_lap_thresholds (track_id, racing_class_id, min_lap_ms) values (?, ?, 9000)",
                track, racingClass);
        assertThat(query.minimumLapsForRace(race.raceId())).containsEntry(race.entryId(), 9_000L);
    }

    @Test
    void theClubMinimumAppliesToAnEventWithNoTrack() {
        clubMinimum(5_000);
        long racingClass = insert("insert into racing_classes (name) values ('No track class') returning id");
        Fixture race = race(null, racingClass);

        assertThat(query.minimumLapsForRace(race.raceId())).containsEntry(race.entryId(), 5_000L);
    }

    @Test
    void aClubMinimumOfZeroIsOff() {
        clubMinimum(0);
        long racingClass = insert("insert into racing_classes (name) values ('Off class') returning id");
        Fixture race = race(null, racingClass);

        assertThat(query.minimumLapsForRace(race.raceId())).isEmpty();
    }

    private record Fixture(long raceId, long entryId) {}

    private void clubMinimum(int ms) {
        if (jdbc.queryForObject("select count(*) from club_profiles", Integer.class) == 0) {
            jdbc.update("insert into club_profiles (name) values ('Min lap club')");
        }
        jdbc.update("update club_profiles set min_lap_ms = ?", ms);
    }

    private Fixture race(Long trackId, long racingClassId) {
        long event = insert("insert into events (name, event_date, status, track_id) "
                + "values ('Min lap event', '2026-06-01', 'IN_PROGRESS', " + trackId + ") returning id");
        long eventClass = insert("insert into event_classes (event_id, racing_class_id, config_snapshot) values ("
                + event + ", " + racingClassId + ", '{}') returning id");
        long round = insert("insert into rounds (event_id, type, round_number, sequence_in_event, status) values ("
                + event + ", 'QUALIFIER', 1, 1, 'PENDING') returning id");
        long race = insert("insert into races (round_id, event_class_id, heat_number, sequence_in_round, "
                + "start_type, status) values (" + round + ", " + eventClass + ", 1, 1, 'GRID', 'PENDING') returning id");
        long entry = insert("insert into entries (event_id, event_class_id, transponder_number, status) values ("
                + event + ", " + eventClass + ", 'M1', 'CONFIRMED') returning id");
        jdbc.update("insert into race_entries (race_id, entry_id) values (?, ?)", race, entry);
        return new Fixture(race, entry);
    }

    private long insert(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
