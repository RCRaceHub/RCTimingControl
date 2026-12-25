package dev.monkeypatch.rctiming.query.entry;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;

/** The entry list one class of a meeting shows an official, competitor names and transponders included. */
@Service
@ReadTransaction
public class AdminEntryQueryService {

    private final DSLContext dsl;
    private final EntryTransponderQuery transponders;

    public AdminEntryQueryService(DSLContext dsl, EntryTransponderQuery transponders) {
        this.dsl = dsl;
        this.transponders = transponders;
    }

    /**
     * Every entry of the class at the meeting, withdrawn ones included, oldest submission first. The competitor name
     * is a left join, so it is null if the competitor row is missing. Each entry carries all its transponder numbers,
     * however many (#1177), as well as the first four by name.
     */
    public List<AdminEntryDto> listEntriesForClass(Long eventId, Long eventClassId) {
        var rows = dsl.select(
                        ENTRIES.ID,
                        ENTRIES.COMPETITOR_ID,
                        COMPETITORS.DISPLAY_NAME,
                        ENTRIES.IMPORTED_TRANSPONDER_NUMBER,
                        ENTRIES.IMPORTED_SECONDARY_TRANSPONDER_NUMBER,
                        ENTRIES.STATUS,
                        ENTRIES.SUBMITTED_AT,
                        ENTRIES.WITHDRAWN_AT)
                .from(ENTRIES)
                .leftJoin(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .where(ENTRIES.EVENT_ID.eq(eventId))
                .and(ENTRIES.EVENT_CLASS_ID.eq(eventClassId))
                .orderBy(ENTRIES.SUBMITTED_AT.asc())
                .fetch();
        Map<Long, List<String>> slots = transponders.slotsByEntry(rows.getValues(ENTRIES.ID));
        return rows.map(r -> {
            List<String> own = slots.get(r.get(ENTRIES.ID));
            return new AdminEntryDto(
                    r.get(ENTRIES.ID),
                    r.get(ENTRIES.COMPETITOR_ID),
                    r.get(COMPETITORS.DISPLAY_NAME),
                    EntryTransponderQuery.slot(own, 0),
                    EntryTransponderQuery.slot(own, 1),
                    r.get(ENTRIES.IMPORTED_TRANSPONDER_NUMBER),
                    r.get(ENTRIES.IMPORTED_SECONDARY_TRANSPONDER_NUMBER),
                    r.get(ENTRIES.STATUS),
                    r.get(ENTRIES.SUBMITTED_AT),
                    r.get(ENTRIES.WITHDRAWN_AT),
                    EntryTransponderQuery.slot(own, 2),
                    EntryTransponderQuery.slot(own, 3),
                    EntryTransponderQuery.numbers(own));
        });
    }
}
