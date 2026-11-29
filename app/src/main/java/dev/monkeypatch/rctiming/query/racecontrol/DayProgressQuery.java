package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
}
