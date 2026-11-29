package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.DayPlansRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.DayPlans.DAY_PLANS;

/** Repository for {@link DayPlan} ({@code day_plans}). Deleting a plan cascades to its spans, groups and classes. */
@Repository
public class DayPlanRepository extends JooqRepository<DayPlan, DayPlansRecord> {

    private static final DayPlanMapper MAPPER = Mappers.getMapper(DayPlanMapper.class);

    public DayPlanRepository(DSLContext dsl) {
        super(dsl, DAY_PLANS, DAY_PLANS.ID);
    }

    /** The event's plans in day order. */
    public List<DayPlan> findByEventId(Long eventId) {
        return findWhere(DAY_PLANS.EVENT_ID.eq(eventId), DAY_PLANS.DAY_NUMBER.asc());
    }

    @Override
    protected DayPlan toEntity(DayPlansRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(DayPlan plan, DayPlansRecord r) {
        MAPPER.toRecord(plan, r);
    }

    @Override
    protected List<Field<?>> insertOnly() {
        return List.of(DAY_PLANS.CREATED_AT);
    }

    @Override
    protected Long idOf(DayPlan plan) {
        return plan.getId();
    }

    @Override
    protected void setId(DayPlan plan, Long id) {
        plan.setId(id);
    }
}
