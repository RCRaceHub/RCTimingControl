package dev.monkeypatch.rctiming.query.competitor;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.CompetitorTransponders.COMPETITOR_TRANSPONDERS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;

/**
 * Who owns a transponder number, from the competitors' transponder lists (#1177): every driver who has the number
 * marked in use, past events, upcoming events and practice alike, most recently seen first. Used to name cars in
 * practice and to suggest owners. An indexed read on the read pool; it may be called from the timing thread.
 */
@Component
@ReadTransaction
public class TransponderOwnerQuery {

    private final DSLContext dsl;

    public TransponderOwnerQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The drivers with the number in use, newest first, one per driver. Empty when nobody has it. */
    public List<TransponderOwnerDto> ownersOf(String number) {
        return dsl.select(COMPETITOR_TRANSPONDERS.COMPETITOR_ID, COMPETITORS.DISPLAY_NAME,
                        COMPETITOR_TRANSPONDERS.LAST_SEEN_AT, COMPETITOR_TRANSPONDERS.SOURCE)
                .from(COMPETITOR_TRANSPONDERS)
                .join(COMPETITORS).on(COMPETITORS.ID.eq(COMPETITOR_TRANSPONDERS.COMPETITOR_ID))
                .where(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(number))
                .and(COMPETITOR_TRANSPONDERS.ACTIVE.isTrue())
                .orderBy(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT.desc(), COMPETITOR_TRANSPONDERS.ID.desc())
                .fetch(r -> new TransponderOwnerDto(r.get(COMPETITOR_TRANSPONDERS.COMPETITOR_ID),
                        r.get(COMPETITORS.DISPLAY_NAME), r.get(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT),
                        r.get(COMPETITOR_TRANSPONDERS.SOURCE)));
    }
}
