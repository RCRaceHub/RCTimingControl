package dev.monkeypatch.rctiming.domain.race;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.jooq.generated.tables.records.RaceEntriesRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;

/** Repository for {@link RaceEntry} ({@code race_entries}). */
@Repository
public class RaceEntryRepository extends JooqRepository<RaceEntry, RaceEntriesRecord> {

    private static final RaceEntryMapper MAPPER = Mappers.getMapper(RaceEntryMapper.class);

    public RaceEntryRepository(DSLContext dsl) {
        super(dsl, RACE_ENTRIES, RACE_ENTRIES.ID);
    }

    public List<RaceEntry> findByRaceIdOrderByGridPosition(Long raceId) {
        return findWhere(RACE_ENTRIES.RACE_ID.eq(raceId), RACE_ENTRIES.GRID_POSITION.asc().nullsFirst(), RACE_ENTRIES.ID.asc());
    }

    public Optional<RaceEntry> findByRaceIdAndEntryId(Long raceId, Long entryId) {
        return findWhere(RACE_ENTRIES.RACE_ID.eq(raceId).and(RACE_ENTRIES.ENTRY_ID.eq(entryId))).stream().findFirst();
    }

    /**
     * The entry's slot in this race.
     *
     * @throws EntityNotFoundException (404) when the entry is not in the race
     */
    public RaceEntry getByRaceIdAndEntryId(Long raceId, Long entryId) {
        return findByRaceIdAndEntryId(raceId, entryId).orElseThrow(
                () -> new EntityNotFoundException("Entry " + entryId + " is not in race " + raceId));
    }

    @Override
    protected RaceEntry toEntity(RaceEntriesRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(RaceEntry raceEntry, RaceEntriesRecord r) {
        MAPPER.toRecord(raceEntry, r);
    }

    @Override
    protected Long idOf(RaceEntry raceEntry) {
        return raceEntry.getId();
    }

    @Override
    protected void setId(RaceEntry raceEntry, Long id) {
        raceEntry.setId(id);
    }
}
