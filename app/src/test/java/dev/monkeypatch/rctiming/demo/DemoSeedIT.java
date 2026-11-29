package dev.monkeypatch.rctiming.demo;

import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanView;
import dev.monkeypatch.rctiming.domain.round.PlannedRoundGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The demo club's seed data (the {@code demo} profile, {@code db/demo}) loads, and its two-day meeting has a plan the
 * day planner can make heats from. Has its own database and context, so the demo rows stay out of the shared one.
 */
@Import(TestHttp.Config.class)
@ActiveProfiles("demo")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoSeedIT {

    private static final Path DATA_DIRECTORY;

    static {
        try {
            DATA_DIRECTORY = Files.createTempDirectory("rctiming-demo-db");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired DayPlanService dayPlans;
    @Autowired PlannedRoundGenerator generator;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("rctiming.database.data-directory", DATA_DIRECTORY::toString);
    }

    @Test
    void theTwoDayMeetingHasEntriesAPlanAndHeatsCanBeMadeFromIt() {
        Long eventId = jdbc.queryForObject("select id from events where name = 'Wyvern Spring Nationals'", Long.class);
        assertThat(jdbc.queryForObject("select count(*) from entries where event_id = ?", Integer.class, eventId))
                .isEqualTo(24);

        DayPlanView plan = dayPlans.get(eventId);
        assertThat(plan.days()).hasSize(2);
        assertThat(dayPlans.problems(eventId)).isEmpty();

        int races = generator.generate(eventId, 6, 2);

        // Practice, qualifying and finals are all made; each class has three finals, on its own day
        assertThat(races).isGreaterThan(10);
        assertThat(jdbc.queryForObject("select count(*) from rounds where event_id = ? and type = 'FINAL'",
                Integer.class, eventId)).isEqualTo(6);
        assertThat(jdbc.queryForList("select count(*) from rounds r join day_spans s on s.id = r.day_span_id "
                + "join day_plans p on p.id = s.day_plan_id where r.event_id = ? and r.type = 'FINAL' "
                + "group by p.day_number order by p.day_number", Integer.class, eventId)).containsExactly(3, 3);
    }
}
