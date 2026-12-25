package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ScrutineeringPicksRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.ScrutineeringDraws.SCRUTINEERING_DRAWS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.ScrutineeringPicks.SCRUTINEERING_PICKS;

/**
 * Repository for {@link ScrutineeringPick} ({@code scrutineering_picks}) and the {@code scrutineering_draws} marker
 * that says an item has been drawn for a round.
 */
@Repository
public class ScrutineeringPickRepository extends JooqRepository<ScrutineeringPick, ScrutineeringPicksRecord> {

    private static final ScrutineeringPickMapper MAPPER = Mappers.getMapper(ScrutineeringPickMapper.class);

    public ScrutineeringPickRepository(DSLContext dsl) {
        super(dsl, SCRUTINEERING_PICKS, SCRUTINEERING_PICKS.ID);
    }

    /** Every pick of a round. */
    public List<ScrutineeringPick> findByRoundId(Long roundId) {
        return findWhere(SCRUTINEERING_PICKS.ROUND_ID.eq(roundId), SCRUTINEERING_PICKS.ID.asc());
    }

    /** True if the entry is picked for the item in the round. */
    public boolean isPicked(Long roundId, Long itemId, Long entryId) {
        return dsl.fetchExists(SCRUTINEERING_PICKS, SCRUTINEERING_PICKS.ROUND_ID.eq(roundId)
                .and(SCRUTINEERING_PICKS.ITEM_ID.eq(itemId)).and(SCRUTINEERING_PICKS.ENTRY_ID.eq(entryId)));
    }

    /** True if the item has already been drawn for the round. */
    public boolean isDrawn(Long roundId, Long itemId) {
        return dsl.fetchExists(SCRUTINEERING_DRAWS,
                SCRUTINEERING_DRAWS.ROUND_ID.eq(roundId).and(SCRUTINEERING_DRAWS.ITEM_ID.eq(itemId)));
    }

    /** Notes that the item has been drawn for the round. */
    public void markDrawn(Long roundId, Long itemId) {
        dsl.insertInto(SCRUTINEERING_DRAWS).set(SCRUTINEERING_DRAWS.ROUND_ID, roundId)
                .set(SCRUTINEERING_DRAWS.ITEM_ID, itemId).onConflictDoNothing().execute();
    }

    /** Throws away the picks of an item in a round, ahead of a redraw. The drawn marker stays. */
    public void deleteByRoundIdAndItemId(Long roundId, Long itemId) {
        dsl.deleteFrom(SCRUTINEERING_PICKS).where(SCRUTINEERING_PICKS.ROUND_ID.eq(roundId)
                .and(SCRUTINEERING_PICKS.ITEM_ID.eq(itemId))).execute();
    }

    /** Removes one pick, if there is one. */
    public void deleteOne(Long roundId, Long itemId, Long entryId) {
        dsl.deleteFrom(SCRUTINEERING_PICKS).where(SCRUTINEERING_PICKS.ROUND_ID.eq(roundId)
                .and(SCRUTINEERING_PICKS.ITEM_ID.eq(itemId)).and(SCRUTINEERING_PICKS.ENTRY_ID.eq(entryId))).execute();
    }

    @Override
    protected ScrutineeringPick toEntity(ScrutineeringPicksRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(ScrutineeringPick e, ScrutineeringPicksRecord r) {
        MAPPER.toRecord(e, r);
    }
}
