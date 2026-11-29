package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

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

    /**
     * One span's races.
     *
     * @param total    races made for the span
     * @param started  races that have started (running, stopped or finished)
     * @param finished races that have finished
     */
    public record SpanRaces(int total, int started, int finished) {}

    /**
     * The race counts of every span of the event that has rounds. Rounds made without a day plan have no span and are
     * left out; a span with no rounds yet, such as finals not generated, is absent from the map. Races with no drivers are not counted.
     *
     * @param eventId the event
     * @return span id to its counts
     */
    public Map<Long, SpanRaces> racesBySpan(long eventId) {
        Map<Long, SpanRaces> out = new HashMap<>();
        dsl.select(ROUNDS.DAY_SPAN_ID,
                        DSL.count().as("total"),
                        DSL.count().filterWhere(RACES.STATUS.in("RUNNING", "STOPPED", "FINISHED")).as("started"),
                        DSL.count().filterWhere(RACES.STATUS.eq("FINISHED")).as("finished"))
                .from(ROUNDS)
                .join(RACES).on(RACES.ROUND_ID.eq(ROUNDS.ID))
                .where(ROUNDS.EVENT_ID.eq(eventId).and(ROUNDS.DAY_SPAN_ID.isNotNull())
                        // A race nobody is in, such as a final left empty by a small field, never runs
                        .and(DSL.exists(DSL.selectOne().from(RACE_ENTRIES).where(RACE_ENTRIES.RACE_ID.eq(RACES.ID)))))
                .groupBy(ROUNDS.DAY_SPAN_ID)
                .forEach(r -> out.put(r.get(ROUNDS.DAY_SPAN_ID), new SpanRaces(
                        r.get("total", Integer.class), r.get("started", Integer.class),
                        r.get("finished", Integer.class))));
        return out;
    }
}
