package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.monkeypatch.rctiming.jooq.generated.tables.PracticeSessions.PRACTICE_SESSIONS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Races.RACES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Rounds.ROUNDS;

/**
 * jOOQ read-side query behind race control's day progress banner (#882): how many races each day plan span has made,
 * how many have started and how many have finished. Runs on the read pool, a committed snapshot.
 */
@Component
@ReadTransaction
public class DayProgressQuery {

    private final DSLContext dsl;

    public DayProgressQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    private record RaceRow(long id, String status) {}

    /**
     * One span's races.
     *
     * @param total    races made for the span that have drivers
     * @param started  races that have started (running, stopped or finished)
     * @param finished races that have finished
     * @param pending  races not yet called to the grid
     * @param raceIds  every counted race, so race control can group its run order by span
     */
    public record SpanRaces(int total, int started, int finished, int pending, List<Long> raceIds) {}

    /**
     * The race counts of every span of the event that has rounds. Rounds made without a day plan have no span and are
     * left out; a span with no rounds yet, such as finals not generated, is absent from the map. Races with no drivers
     * are not counted.
     *
     * @param eventId the event
     * @return span id to its counts
     */
    public Map<Long, SpanRaces> racesBySpan(long eventId) {
        Map<Long, List<RaceRow>> bySpan = new HashMap<>();
        dsl.select(RACES.ID, RACES.STATUS, ROUNDS.DAY_SPAN_ID)
                .from(ROUNDS)
                .join(RACES).on(RACES.ROUND_ID.eq(ROUNDS.ID))
                .where(ROUNDS.EVENT_ID.eq(eventId).and(ROUNDS.DAY_SPAN_ID.isNotNull())
                        // A race nobody is in, such as a final left empty by a small field, never runs
                        .and(DSL.exists(DSL.selectOne().from(RACE_ENTRIES).where(RACE_ENTRIES.RACE_ID.eq(RACES.ID)))))
                .forEach(r -> bySpan.computeIfAbsent(r.get(ROUNDS.DAY_SPAN_ID), k -> new ArrayList<>())
                        .add(new RaceRow(r.get(RACES.ID), r.get(RACES.STATUS))));
        Map<Long, SpanRaces> out = new HashMap<>();
        bySpan.forEach((span, races) -> {
            int started = 0;
            int finished = 0;
            int pending = 0;
            List<Long> ids = new ArrayList<>();
            for (RaceRow race : races) {
                String status = race.status();
                ids.add(race.id());
                started += status.equals("RUNNING") || status.equals("STOPPED") || status.equals("FINISHED") ? 1 : 0;
                finished += status.equals("FINISHED") ? 1 : 0;
                pending += status.equals("PENDING") ? 1 : 0;
            }
            out.put(span, new SpanRaces(races.size(), started, finished, pending, List.copyOf(ids)));
        });
        return out;
    }

    /**
     * A race still to run, for estimating when the day finishes when it has no plan.
     *
     * @param eventClassId the class the race is for, whose format gives its length and gap
     * @param roundType    PRACTICE, QUALIFIER or FINAL
     */
    public record RemainingRace(long eventClassId, String roundType) {}

    /**
     * The event's races that have not finished (not yet called, on the grid, running or stopped), with drivers in
     * them and not abandoned, for the run-order estimate of an unplanned event (#1031).
     */
    public List<RemainingRace> remainingRaces(long eventId) {
        return dsl.select(RACES.EVENT_CLASS_ID, ROUNDS.TYPE)
                .from(ROUNDS)
                .join(RACES).on(RACES.ROUND_ID.eq(ROUNDS.ID))
                .where(ROUNDS.EVENT_ID.eq(eventId)
                        .and(RACES.STATUS.in("PENDING", "GRID", "RUNNING", "STOPPED"))
                        .and(DSL.exists(DSL.selectOne().from(RACE_ENTRIES).where(RACE_ENTRIES.RACE_ID.eq(RACES.ID)))))
                .fetch(r -> new RemainingRace(r.get(RACES.EVENT_CLASS_ID), r.get(ROUNDS.TYPE)));
    }

    /**
     * When the first race started in each day plan span, by span id, with the races of rounds that have no span
     * under key 0. A span with no started race is absent. Used for the day's actual start (#1031).
     */
    public Map<Long, Instant> firstStartBySpan(long eventId) {
        Map<Long, Instant> out = new HashMap<>();
        var span = DSL.coalesce(ROUNDS.DAY_SPAN_ID, 0L);
        dsl.select(span, DSL.min(RACES.STARTED_AT))
                .from(ROUNDS)
                .join(RACES).on(RACES.ROUND_ID.eq(ROUNDS.ID))
                .where(ROUNDS.EVENT_ID.eq(eventId).and(RACES.STARTED_AT.isNotNull()))
                .groupBy(span)
                .forEach(r -> out.put(r.value1(), r.value2()));
        return out;
    }

    /**
     * The open practice sessions run from a free practice span of the day plan.
     *
     * @param sessionId the running session, else the latest one
     * @param running   whether one of the span's sessions is running now
     * @param stopped   whether one of the span's sessions has been stopped, which means the span has been run
     */
    public record PracticeRun(long sessionId, boolean running, boolean stopped) {}

    /**
     * The practice sessions of the event started from day plan spans, by span id. A span nobody started one for is
     * absent.
     *
     * @param eventId the event
     * @return span id to its practice run
     */
    public Map<Long, PracticeRun> practiceBySpan(long eventId) {
        Map<Long, PracticeRun> out = new HashMap<>();
        dsl.select(PRACTICE_SESSIONS.ID, PRACTICE_SESSIONS.STATUS, PRACTICE_SESSIONS.DAY_SPAN_ID)
                .from(PRACTICE_SESSIONS)
                .where(PRACTICE_SESSIONS.EVENT_ID.eq(eventId).and(PRACTICE_SESSIONS.DAY_SPAN_ID.isNotNull()))
                .orderBy(PRACTICE_SESSIONS.ID)
                .forEach(r -> {
                    String status = r.get(PRACTICE_SESSIONS.STATUS);
                    PracticeRun before = out.get(r.get(PRACTICE_SESSIONS.DAY_SPAN_ID));
                    boolean running = status.equals("RUNNING") || (before != null && before.running());
                    boolean stopped = status.equals("STOPPED") || (before != null && before.stopped());
                    // The latest session is the one to show, but a running one is kept over a later idle one
                    long id = before != null && before.running() && !status.equals("RUNNING")
                            ? before.sessionId() : r.get(PRACTICE_SESSIONS.ID);
                    out.put(r.get(PRACTICE_SESSIONS.DAY_SPAN_ID), new PracticeRun(id, running, stopped));
                });
        return out;
    }
}
