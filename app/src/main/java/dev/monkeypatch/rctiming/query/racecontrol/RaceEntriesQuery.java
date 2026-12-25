package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Races.RACES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ResultSnapshots.RESULT_SNAPSHOTS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Rounds.ROUNDS;

/**
 * The grid for one race: who is in it, in grid order, with their competitor names, locks and how they did in the
 * class's earlier rounds.
 */
@Component
@ReadTransaction
public class RaceEntriesQuery {

    private final DSLContext dsl;
    private final ResultSnapshotJson snapshotJson;

    public RaceEntriesQuery(DSLContext dsl, ResultSnapshotJson snapshotJson) {
        this.dsl = dsl;
        this.snapshotJson = snapshotJson;
    }

    /**
     * The race's drivers in grid position order, with entries that have no grid position last. Each carries the
     * driver's latest earlier result in the same class of the same event (any earlier practice or qualifying round
     * with a stored result), so the heat organiser can show how they did last time.
     */
    public List<RaceEntryDto> findForRace(long raceId) {
        Map<Long, Previous> previous = previousResults(raceId);
        return dsl
                .select(
                        RACE_ENTRIES.ENTRY_ID,
                        RACE_ENTRIES.CAR_NUMBER,
                        RACE_ENTRIES.GRID_POSITION,
                        RACE_ENTRIES.LOCKED,
                        ENTRIES.TRANSPONDER_NUMBER,
                        ENTRIES.SECONDARY_TRANSPONDER_NUMBER,
                        DSL.coalesce(COMPETITORS.DISPLAY_NAME, DSL.val("Unknown")).as("driverName"))
                .from(RACE_ENTRIES)
                .join(ENTRIES).on(ENTRIES.ID.eq(RACE_ENTRIES.ENTRY_ID))
                .leftJoin(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .where(RACE_ENTRIES.RACE_ID.eq(raceId))
                .orderBy(RACE_ENTRIES.GRID_POSITION.asc().nullsLast())
                .fetch(r -> {
                    Previous p = previous.get(r.get(RACE_ENTRIES.ENTRY_ID));
                    return new RaceEntryDto(
                            r.get(RACE_ENTRIES.ENTRY_ID),
                            r.get("driverName", String.class),
                            Objects.toString(r.get(RACE_ENTRIES.CAR_NUMBER), null),
                            r.get(RACE_ENTRIES.GRID_POSITION),
                            r.get(RACE_ENTRIES.LOCKED),
                            p == null ? null : p.label(),
                            p == null ? null : p.position(),
                            p == null ? null : p.bestLapMs(),
                            transponders(r.get(ENTRIES.TRANSPONDER_NUMBER),
                                    r.get(ENTRIES.SECONDARY_TRANSPONDER_NUMBER)));
                });
    }

    /** The entry's primary number and, when it has one that differs, its secondary number. */
    private static List<String> transponders(String primary, String secondary) {
        return secondary == null || secondary.isBlank() || secondary.equals(primary)
                ? List.of(primary) : List.of(primary, secondary);
    }

    /** Each driver's latest earlier result of the race's class in its event, by entry id. */
    private Map<Long, Previous> previousResults(long raceId) {
        Record here = dsl.select(RACES.EVENT_CLASS_ID, ROUNDS.EVENT_ID, ROUNDS.SEQUENCE_IN_EVENT)
                .from(RACES).join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(RACES.ID.eq(raceId)).fetchOne();
        Map<Long, Previous> byEntry = new HashMap<>();
        if (here == null) {
            return byEntry;
        }
        // Latest round first, so the first result seen for a driver is their most recent one
        var earlier = dsl.select(RACES.ID, ROUNDS.TYPE, ROUNDS.ROUND_NUMBER, RESULT_SNAPSHOTS.POSITIONS_JSON)
                .from(RESULT_SNAPSHOTS)
                .join(RACES).on(RACES.ID.eq(RESULT_SNAPSHOTS.RACE_ID))
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(ROUNDS.EVENT_ID.eq(here.get(ROUNDS.EVENT_ID)))
                .and(RACES.EVENT_CLASS_ID.eq(here.get(RACES.EVENT_CLASS_ID)))
                .and(ROUNDS.SEQUENCE_IN_EVENT.lt(here.get(ROUNDS.SEQUENCE_IN_EVENT)))
                .and(RACES.FINAL_LETTER.isNull())
                .orderBy(ROUNDS.SEQUENCE_IN_EVENT.desc(), RACES.HEAT_NUMBER.asc())
                .fetch();
        for (Record snapshot : earlier) {
            String type = snapshot.get(ROUNDS.TYPE);
            String label = "QUALIFIER".equals(type) ? "Q" + snapshot.get(ROUNDS.ROUND_NUMBER) : "Practice";
            for (ResultSnapshotDto.ResultRow row : snapshotJson.positions(
                    snapshot.get(RACES.ID), snapshot.get(RESULT_SNAPSHOTS.POSITIONS_JSON))) {
                if (!row.dns()) {
                    byEntry.putIfAbsent(row.entryId(), new Previous(label, row.position(), row.bestLapMs()));
                }
            }
        }
        return byEntry;
    }

    private record Previous(String label, int position, Long bestLapMs) {}
}
