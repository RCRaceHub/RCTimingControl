package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.DaySpansRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.DaySpans.DAY_SPANS;

/** Repository for {@link DaySpan} ({@code day_spans}). */
@Repository
public class DaySpanRepository extends JooqRepository<DaySpan, DaySpansRecord> {

    private static final DayPlanMapper MAPPER = Mappers.getMapper(DayPlanMapper.class);

    public DaySpanRepository(DSLContext dsl) {
        super(dsl, DAY_SPANS, DAY_SPANS.ID);
    }

    /** A day's spans in running order. */
    public List<DaySpan> findByDayPlanId(Long dayPlanId) {
        return findWhere(DAY_SPANS.DAY_PLAN_ID.eq(dayPlanId), DAY_SPANS.POSITION.asc());
    }

    @Override
    protected DaySpan toEntity(DaySpansRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(DaySpan span, DaySpansRecord r) {
        MAPPER.toRecord(span, r);
    }

    @Override
    protected Long idOf(DaySpan span) {
        return span.getId();
    }

    @Override
    protected void setId(DaySpan span, Long id) {
        span.setId(id);
    }
}
