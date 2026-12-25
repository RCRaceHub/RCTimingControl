package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ScrutineeringItemsRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.ScrutineeringItems.SCRUTINEERING_ITEMS;

/** Repository for {@link ScrutineeringItem} ({@code scrutineering_items}). */
@Repository
public class ScrutineeringItemRepository extends JooqRepository<ScrutineeringItem, ScrutineeringItemsRecord> {

    private static final ScrutineeringItemMapper MAPPER = Mappers.getMapper(ScrutineeringItemMapper.class);

    public ScrutineeringItemRepository(DSLContext dsl) {
        super(dsl, SCRUTINEERING_ITEMS, SCRUTINEERING_ITEMS.ID);
    }

    /** The club's template for a racing class, in the order shown. */
    public List<ScrutineeringItem> findByRacingClassId(Long racingClassId) {
        return findWhere(SCRUTINEERING_ITEMS.RACING_CLASS_ID.eq(racingClassId),
                SCRUTINEERING_ITEMS.SORT_ORDER.asc(), SCRUTINEERING_ITEMS.ID.asc());
    }

    /** An event class's own copy of the checklist, in the order shown. */
    public List<ScrutineeringItem> findByEventClassId(Long eventClassId) {
        return findWhere(SCRUTINEERING_ITEMS.EVENT_CLASS_ID.eq(eventClassId),
                SCRUTINEERING_ITEMS.SORT_ORDER.asc(), SCRUTINEERING_ITEMS.ID.asc());
    }

    /** Removes a racing class's template, ahead of saving the edited one. Event copies are not touched. */
    public void deleteByRacingClassId(Long racingClassId) {
        dsl.deleteFrom(SCRUTINEERING_ITEMS).where(SCRUTINEERING_ITEMS.RACING_CLASS_ID.eq(racingClassId)).execute();
    }

    @Override
    protected ScrutineeringItem toEntity(ScrutineeringItemsRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(ScrutineeringItem e, ScrutineeringItemsRecord r) {
        MAPPER.toRecord(e, r);
    }
}
