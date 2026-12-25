package dev.monkeypatch.rctiming.domain.practice;

import dev.monkeypatch.rctiming.domain.competitor.CompetitorTransponderRepository;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorTransponderSource;
import dev.monkeypatch.rctiming.jooq.generated.tables.records.PracticeDriversRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.PracticeDrivers.PRACTICE_DRIVERS;

/** Repository for {@link PracticeDriver} ({@code practice_drivers}). */
@Repository
public class PracticeDriverRepository extends JooqRepository<PracticeDriver, PracticeDriversRecord> {

    private static final PracticeDriverMapper MAPPER = Mappers.getMapper(PracticeDriverMapper.class);

    private final CompetitorTransponderRepository competitorTransponders;

    public PracticeDriverRepository(DSLContext dsl, CompetitorTransponderRepository competitorTransponders) {
        super(dsl, PRACTICE_DRIVERS, PRACTICE_DRIVERS.ID);
        this.competitorTransponders = competitorTransponders;
    }

    /**
     * Saves the naming and adds the number to the competitor's transponder list (#1177), so a driver named in
     * practice is matched by their number next time. Uses the naming's time, so saving it again changes nothing.
     */
    @Override
    public PracticeDriver save(PracticeDriver driver) {
        PracticeDriver saved = super.save(driver);
        if (saved.getCompetitorId() != null && saved.getTransponderNumber() != null
                && !saved.getTransponderNumber().isBlank()) {
            // super.save stamps the creation time of an InsertOnlyCreatedAt entity
            Instant named = saved.getCreatedAt();
            competitorTransponders.recordUse(saved.getCompetitorId(), saved.getTransponderNumber().trim(),
                    CompetitorTransponderSource.PRACTICE, named, named, false);
        }
        return saved;
    }

    public List<PracticeDriver> findByPracticeSessionId(Long practiceSessionId) {
        return findWhere(PRACTICE_DRIVERS.PRACTICE_SESSION_ID.eq(practiceSessionId), PRACTICE_DRIVERS.ID.asc());
    }

    public Optional<PracticeDriver> findByPracticeSessionIdAndTransponderNumber(
            Long practiceSessionId, String transponderNumber) {
        return findWhere(PRACTICE_DRIVERS.PRACTICE_SESSION_ID.eq(practiceSessionId)
                .and(PRACTICE_DRIVERS.TRANSPONDER_NUMBER.eq(transponderNumber))).stream().findFirst();
    }

    /**
     * Moves the transponders named as one competitor to another, as a merge does (#123). A transponder is named once
     * per session, so no two rows can end up the same. It also moves the first competitor's transponder list to the
     * second (#1177), so a merge loses none of the numbers' history.
     */
    @Transactional
    public void moveCompetitor(Long fromCompetitorId, Long toCompetitorId) {
        competitorTransponders.moveAll(fromCompetitorId, toCompetitorId);
        dsl.update(PRACTICE_DRIVERS)
                .set(PRACTICE_DRIVERS.COMPETITOR_ID, toCompetitorId)
                .where(PRACTICE_DRIVERS.COMPETITOR_ID.eq(fromCompetitorId))
                .execute();
    }

    @Override
    protected PracticeDriver toEntity(PracticeDriversRecord r) {
        PracticeDriver e = MAPPER.toEntity(r);
        e.setId(r.getId());
        return e;
    }

    @Override
    protected void toRecord(PracticeDriver d, PracticeDriversRecord r) {
        MAPPER.toRecord(d, r);
    }
}
