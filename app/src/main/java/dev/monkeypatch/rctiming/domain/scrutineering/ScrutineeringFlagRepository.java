package dev.monkeypatch.rctiming.domain.scrutineering;

import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Races.RACES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ScrutineeringFlags.SCRUTINEERING_FLAGS;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ScrutineeringFlagsRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import java.util.List;
import java.util.Optional;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

/** Repository for {@link ScrutineeringFlag} ({@code scrutineering_flags}). */
@Repository
public class ScrutineeringFlagRepository extends JooqRepository<ScrutineeringFlag, ScrutineeringFlagsRecord> {

    private static final ScrutineeringFlagMapper MAPPER = Mappers.getMapper(ScrutineeringFlagMapper.class);

    public ScrutineeringFlagRepository(DSLContext dsl) {
        super(dsl, SCRUTINEERING_FLAGS, SCRUTINEERING_FLAGS.ID);
    }

    /** Every flag of an event, newest first. */
    public List<ScrutineeringFlag> findByEventId(Long eventId) {
        return findWhere(SCRUTINEERING_FLAGS.EVENT_ID.eq(eventId), SCRUTINEERING_FLAGS.ID.desc());
    }

    /** The open flag of a kind for an entry (in a race, for a post-race flag), if there is one. */
    public Optional<ScrutineeringFlag> findOpen(Long entryId, ScrutineeringFlagKind kind, Long raceId) {
        var condition = SCRUTINEERING_FLAGS.ENTRY_ID.eq(entryId).and(SCRUTINEERING_FLAGS.KIND.eq(kind.name()))
                .and(SCRUTINEERING_FLAGS.STATUS.eq(ScrutineeringFlagStatus.OPEN.name()));
        if (raceId != null) {
            condition = condition.and(SCRUTINEERING_FLAGS.RACE_ID.eq(raceId));
        }
        return findWhere(condition, SCRUTINEERING_FLAGS.ID.asc()).stream().findFirst();
    }

    /** Entry ids with an open recheck flag in the event, which may not start until a scrutineer clears it. */
    public List<Long> findOpenRecheckEntryIds(Long eventId) {
        return dsl.selectDistinct(SCRUTINEERING_FLAGS.ENTRY_ID).from(SCRUTINEERING_FLAGS)
                .where(SCRUTINEERING_FLAGS.EVENT_ID.eq(eventId)
                        .and(SCRUTINEERING_FLAGS.KIND.eq(ScrutineeringFlagKind.RECHECK.name()))
                        .and(SCRUTINEERING_FLAGS.STATUS.eq(ScrutineeringFlagStatus.OPEN.name())))
                .fetch(SCRUTINEERING_FLAGS.ENTRY_ID);
    }

    /** Entry ids whose result in the race is voided by a confirmed post-race flag. */
    public List<Long> findVoidedEntryIds(Long raceId) {
        return dsl.selectDistinct(SCRUTINEERING_FLAGS.ENTRY_ID).from(SCRUTINEERING_FLAGS)
                .where(SCRUTINEERING_FLAGS.RACE_ID.eq(raceId)
                        .and(SCRUTINEERING_FLAGS.KIND.eq(ScrutineeringFlagKind.POST_RACE.name()))
                        .and(SCRUTINEERING_FLAGS.STATUS.eq(ScrutineeringFlagStatus.CONFIRMED.name())))
                .fetch(SCRUTINEERING_FLAGS.ENTRY_ID);
    }

    /** Ids of the races on the grid (called, not started) that the entry is in. */
    public List<Long> findGridRaceIdsOfEntry(Long entryId) {
        return dsl.select(RACES.ID).from(RACE_ENTRIES).join(RACES).on(RACES.ID.eq(RACE_ENTRIES.RACE_ID))
                .where(RACE_ENTRIES.ENTRY_ID.eq(entryId).and(RACES.STATUS.eq("GRID")))
                .fetch(RACES.ID);
    }

    @Override
    protected ScrutineeringFlag toEntity(ScrutineeringFlagsRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(ScrutineeringFlag e, ScrutineeringFlagsRecord r) {
        MAPPER.toRecord(e, r);
    }
}
