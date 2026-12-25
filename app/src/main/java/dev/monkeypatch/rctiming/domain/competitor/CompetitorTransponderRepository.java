package dev.monkeypatch.rctiming.domain.competitor;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.CompetitorTransponders.COMPETITOR_TRANSPONDERS;

/**
 * Reads and writes {@code competitor_transponders} (#1177). It has no entity: a row is a plain
 * {@link CompetitorTransponder}. Writes join the caller's transaction on the write connection. Reads use the read
 * pool, so they see only committed rows and never wait for a write in progress.
 */
@Repository
public class CompetitorTransponderRepository {

    private final DSLContext dsl;

    public CompetitorTransponderRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /**
     * Notes that the competitor used the number. A new number is added with {@code insertAt} as first and last seen.
     * One the competitor already has only moves to a later {@code at} (and is in use again, having been used), never
     * backwards, so saving the same entry or importing the same file again changes nothing. When {@code reactivate}
     * is set, a number marked no longer in use is also brought back whatever the time: for an official adding it by
     * hand. An existing row keeps its source, first-seen time and label.
     */
    @Transactional
    public void recordUse(Long competitorId, String number, CompetitorTransponderSource source, Instant at,
                          Instant insertAt, boolean reactivate) {
        dsl.insertInto(COMPETITOR_TRANSPONDERS)
                .set(COMPETITOR_TRANSPONDERS.COMPETITOR_ID, competitorId)
                .set(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER, number)
                .set(COMPETITOR_TRANSPONDERS.SOURCE, source.name())
                .set(COMPETITOR_TRANSPONDERS.FIRST_SEEN_AT, insertAt)
                .set(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT, insertAt)
                .onConflict(COMPETITOR_TRANSPONDERS.COMPETITOR_ID, COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER)
                .doNothing().execute();
        dsl.update(COMPETITOR_TRANSPONDERS)
                .set(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT, at)
                .set(COMPETITOR_TRANSPONDERS.ACTIVE, true)
                .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(competitorId)
                        .and(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(number))
                        .and(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT.lt(at)))
                .execute();
        if (reactivate) {
            setActive(competitorId, number, true);
        }
    }

    /** Clears every label on the competitor's numbers, for an anonymise: a label such as a nickname can be personal. */
    @Transactional
    public void clearLabels(Long competitorId) {
        dsl.update(COMPETITOR_TRANSPONDERS).setNull(COMPETITOR_TRANSPONDERS.LABEL)
                .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(competitorId)).execute();
    }

    /** Marks the competitor's number in use or no longer in use. Returns false if the competitor has no such number. */
    @Transactional
    public boolean setActive(Long competitorId, String number, boolean active) {
        return dsl.update(COMPETITOR_TRANSPONDERS).set(COMPETITOR_TRANSPONDERS.ACTIVE, active)
                .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(competitorId)
                        .and(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(number)))
                .execute() > 0;
    }

    /** Sets or clears the label of the competitor's number. Returns false if the competitor has no such number. */
    @Transactional
    public boolean setLabel(Long competitorId, String number, String label) {
        return dsl.update(COMPETITOR_TRANSPONDERS).set(COMPETITOR_TRANSPONDERS.LABEL, label)
                .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(competitorId)
                        .and(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(number)))
                .execute() > 0;
    }

    /**
     * Moves every number of {@code fromId} to {@code toId} for a competitor merge, so no history is lost. A number
     * both have becomes one row with the earlier first-seen and later last-seen time, active if either was.
     */
    @Transactional
    public void moveAll(Long fromId, Long toId) {
        for (CompetitorTransponder t : findByCompetitor(fromId)) {
            dsl.insertInto(COMPETITOR_TRANSPONDERS)
                    .set(COMPETITOR_TRANSPONDERS.COMPETITOR_ID, toId)
                    .set(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER, t.transponderNumber())
                    .set(COMPETITOR_TRANSPONDERS.LABEL, t.label())
                    .set(COMPETITOR_TRANSPONDERS.SOURCE, t.source().name())
                    .set(COMPETITOR_TRANSPONDERS.ACTIVE, t.active())
                    .set(COMPETITOR_TRANSPONDERS.FIRST_SEEN_AT, t.firstSeenAt())
                    .set(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT, t.lastSeenAt())
                    .onConflict(COMPETITOR_TRANSPONDERS.COMPETITOR_ID, COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER)
                    .doNothing().execute();
            dsl.update(COMPETITOR_TRANSPONDERS)
                    .set(COMPETITOR_TRANSPONDERS.FIRST_SEEN_AT, t.firstSeenAt())
                    .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(toId)
                            .and(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(t.transponderNumber()))
                            .and(COMPETITOR_TRANSPONDERS.FIRST_SEEN_AT.gt(t.firstSeenAt())))
                    .execute();
            dsl.update(COMPETITOR_TRANSPONDERS)
                    .set(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT, t.lastSeenAt())
                    .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(toId)
                            .and(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(t.transponderNumber()))
                            .and(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT.lt(t.lastSeenAt())))
                    .execute();
            if (t.active()) {
                setActive(toId, t.transponderNumber(), true);
            }
            if (t.label() != null) {
                // The kept driver's own label wins; the duplicate's fills a gap
                dsl.update(COMPETITOR_TRANSPONDERS).set(COMPETITOR_TRANSPONDERS.LABEL, t.label())
                        .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(toId)
                                .and(COMPETITOR_TRANSPONDERS.TRANSPONDER_NUMBER.eq(t.transponderNumber()))
                                .and(COMPETITOR_TRANSPONDERS.LABEL.isNull()))
                        .execute();
            }
        }
        dsl.deleteFrom(COMPETITOR_TRANSPONDERS).where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(fromId)).execute();
    }

    /** The competitor's numbers, most recently seen first. */
    @ReadTransaction
    public List<CompetitorTransponder> findByCompetitor(Long competitorId) {
        return dsl.selectFrom(COMPETITOR_TRANSPONDERS)
                .where(COMPETITOR_TRANSPONDERS.COMPETITOR_ID.eq(competitorId))
                .orderBy(COMPETITOR_TRANSPONDERS.LAST_SEEN_AT.desc(), COMPETITOR_TRANSPONDERS.ID.desc())
                .fetch(r -> new CompetitorTransponder(r.getId(), r.getCompetitorId(), r.getTransponderNumber(),
                        r.getLabel(), CompetitorTransponderSource.valueOf(r.getSource()),
                        Boolean.TRUE.equals(r.getActive()), r.getFirstSeenAt(), r.getLastSeenAt()));
    }
}
