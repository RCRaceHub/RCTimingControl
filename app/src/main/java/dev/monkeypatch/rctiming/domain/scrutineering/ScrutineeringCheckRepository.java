package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ScrutineeringChecksRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.ScrutineeringChecks.SCRUTINEERING_CHECKS;

/** Repository for {@link ScrutineeringCheck} ({@code scrutineering_checks}). */
@Repository
public class ScrutineeringCheckRepository extends JooqRepository<ScrutineeringCheck, ScrutineeringChecksRecord> {

    private static final ScrutineeringCheckMapper MAPPER = Mappers.getMapper(ScrutineeringCheckMapper.class);

    public ScrutineeringCheckRepository(DSLContext dsl) {
        super(dsl, SCRUTINEERING_CHECKS, SCRUTINEERING_CHECKS.ID);
    }

    /** Every check of an entry, oldest first, so the last one for an item is the one that counts. */
    public List<ScrutineeringCheck> findByEntryId(Long entryId) {
        return findWhere(SCRUTINEERING_CHECKS.ENTRY_ID.eq(entryId),
                SCRUTINEERING_CHECKS.CHECKED_AT.asc(), SCRUTINEERING_CHECKS.ID.asc());
    }

    @Override
    protected ScrutineeringCheck toEntity(ScrutineeringChecksRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(ScrutineeringCheck e, ScrutineeringChecksRecord r) {
        MAPPER.toRecord(e, r);
    }
}
