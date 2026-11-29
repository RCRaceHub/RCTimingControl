package dev.monkeypatch.rctiming.experimental;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.ExperimentalSettings.EXPERIMENTAL_SETTINGS;

/**
 * The one row of {@code experimental_settings} (#886): the JSON text of {@link ExperimentalSettings}. A plain
 * repository, because the row has no entity. Writes must run in the caller's write transaction.
 */
@Repository
public class ExperimentalSettingsRepository {

    private static final long ROW = 1L;

    private final DSLContext dsl;

    public ExperimentalSettingsRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The saved JSON, or empty when nothing has been saved yet. */
    public Optional<String> find() {
        return dsl.select(EXPERIMENTAL_SETTINGS.SETTINGS).from(EXPERIMENTAL_SETTINGS)
                .where(EXPERIMENTAL_SETTINGS.ID.eq(ROW)).fetchOptional(EXPERIMENTAL_SETTINGS.SETTINGS);
    }

    /** Saves the JSON and the time it was saved, creating the row the first time. */
    public void save(String settings, Instant now) {
        int updated = dsl.update(EXPERIMENTAL_SETTINGS).set(EXPERIMENTAL_SETTINGS.SETTINGS, settings)
                .set(EXPERIMENTAL_SETTINGS.UPDATED_AT, now.truncatedTo(ChronoUnit.MICROS))
                .where(EXPERIMENTAL_SETTINGS.ID.eq(ROW)).execute();
        if (updated == 0) {
            dsl.insertInto(EXPERIMENTAL_SETTINGS).set(EXPERIMENTAL_SETTINGS.ID, ROW)
                    .set(EXPERIMENTAL_SETTINGS.SETTINGS, settings)
                    .set(EXPERIMENTAL_SETTINGS.UPDATED_AT, now.truncatedTo(ChronoUnit.MICROS)).execute();
        }
    }
}
