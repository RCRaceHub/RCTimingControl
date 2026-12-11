package dev.monkeypatch.rctiming.domain.speech;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.SpokenAbbreviations.SPOKEN_ABBREVIATIONS;

/**
 * The one row of {@code spoken_abbreviations} (AUDIO-29): the club's list as JSON text. A plain repository, because
 * the row has no entity. Writes must run in the caller's write transaction.
 */
@Repository
public class SpokenAbbreviationsRepository {

    private static final long ROW = 1L;

    private final DSLContext dsl;

    public SpokenAbbreviationsRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The saved JSON, or empty when the club has not saved a list. */
    public Optional<String> find() {
        return dsl.select(SPOKEN_ABBREVIATIONS.ENTRIES).from(SPOKEN_ABBREVIATIONS)
                .where(SPOKEN_ABBREVIATIONS.ID.eq(ROW)).fetchOptional(SPOKEN_ABBREVIATIONS.ENTRIES);
    }

    /** Saves the JSON and the time, creating the row the first time. */
    public void save(String entries, Instant now) {
        int updated = dsl.update(SPOKEN_ABBREVIATIONS).set(SPOKEN_ABBREVIATIONS.ENTRIES, entries)
                .set(SPOKEN_ABBREVIATIONS.UPDATED_AT, now.truncatedTo(ChronoUnit.MICROS))
                .where(SPOKEN_ABBREVIATIONS.ID.eq(ROW)).execute();
        if (updated == 0) {
            dsl.insertInto(SPOKEN_ABBREVIATIONS).set(SPOKEN_ABBREVIATIONS.ID, ROW)
                    .set(SPOKEN_ABBREVIATIONS.ENTRIES, entries)
                    .set(SPOKEN_ABBREVIATIONS.UPDATED_AT, now.truncatedTo(ChronoUnit.MICROS)).execute();
        }
    }

    /** Removes the saved list, so the built-in one applies again. */
    public void delete() {
        dsl.deleteFrom(SPOKEN_ABBREVIATIONS).where(SPOKEN_ABBREVIATIONS.ID.eq(ROW)).execute();
    }
}
