package dev.monkeypatch.rctiming.domain.race;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.LapSplitsRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.LapSplits.LAP_SPLITS;

/** Repository for {@link LapSplit} ({@code lap_splits}). */
@Repository
public class LapSplitRepository extends JooqRepository<LapSplit, LapSplitsRecord> {

    private static final LapSplitMapper MAPPER = Mappers.getMapper(LapSplitMapper.class);

    public LapSplitRepository(DSLContext dsl) {
        super(dsl, LAP_SPLITS, LAP_SPLITS.ID);
    }

    /** The race's splits, oldest first. */
    public List<LapSplit> findByRaceIdOrderBySplitAt(Long raceId) {
        return findWhere(LAP_SPLITS.RACE_ID.eq(raceId), LAP_SPLITS.SPLIT_AT.asc(), LAP_SPLITS.ID.asc());
    }

    /** Whether that lap of that car has been split already. */
    public boolean existsByRaceIdAndEntryIdAndLapNumber(Long raceId, Long entryId, int lapNumber) {
        return dsl.fetchExists(LAP_SPLITS, LAP_SPLITS.RACE_ID.eq(raceId), LAP_SPLITS.ENTRY_ID.eq(entryId),
                LAP_SPLITS.LAP_NUMBER.eq(lapNumber));
    }

    /** Removes the race's splits, such as when the race is restarted to run again. */
    public void deleteByRaceId(Long raceId) {
        dsl.deleteFrom(LAP_SPLITS).where(LAP_SPLITS.RACE_ID.eq(raceId)).execute();
    }

    @Override
    protected LapSplit toEntity(LapSplitsRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(LapSplit s, LapSplitsRecord r) {
        MAPPER.toRecord(s, r);
    }
}
