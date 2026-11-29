package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.DayClassGroupsRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.DayClassGroups.DAY_CLASS_GROUPS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.DayGroupClasses.DAY_GROUP_CLASSES;

/**
 * Repository for {@link DayClassGroup} ({@code day_class_groups}) and its member classes
 * ({@code day_group_classes}, which has no entity: a group's classes are plain event class ids).
 */
@Repository
public class DayClassGroupRepository extends JooqRepository<DayClassGroup, DayClassGroupsRecord> {

    private static final DayPlanMapper MAPPER = Mappers.getMapper(DayPlanMapper.class);

    public DayClassGroupRepository(DSLContext dsl) {
        super(dsl, DAY_CLASS_GROUPS, DAY_CLASS_GROUPS.ID);
    }

    /** A span's groups in order. */
    public List<DayClassGroup> findBySpanId(Long spanId) {
        return findWhere(DAY_CLASS_GROUPS.SPAN_ID.eq(spanId), DAY_CLASS_GROUPS.POSITION.asc());
    }

    /** The event class ids in a group, in id order. */
    public List<Long> findClassIds(Long groupId) {
        return dsl.select(DAY_GROUP_CLASSES.EVENT_CLASS_ID).from(DAY_GROUP_CLASSES)
                .where(DAY_GROUP_CLASSES.GROUP_ID.eq(groupId))
                .orderBy(DAY_GROUP_CLASSES.EVENT_CLASS_ID).fetch(DAY_GROUP_CLASSES.EVENT_CLASS_ID);
    }

    /**
     * Replaces the group's member classes. The database refuses a class that is already in another group of the
     * same span, which the service checks first so it can say which.
     */
    @Transactional
    public void replaceClasses(Long groupId, Long spanId, Collection<Long> eventClassIds) {
        dsl.deleteFrom(DAY_GROUP_CLASSES).where(DAY_GROUP_CLASSES.GROUP_ID.eq(groupId)).execute();
        for (Long eventClassId : eventClassIds) {
            dsl.insertInto(DAY_GROUP_CLASSES).set(DAY_GROUP_CLASSES.GROUP_ID, groupId)
                    .set(DAY_GROUP_CLASSES.SPAN_ID, spanId).set(DAY_GROUP_CLASSES.EVENT_CLASS_ID, eventClassId)
                    .execute();
        }
    }

    @Override
    protected DayClassGroup toEntity(DayClassGroupsRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(DayClassGroup group, DayClassGroupsRecord r) {
        MAPPER.toRecord(group, r);
    }

    @Override
    protected Long idOf(DayClassGroup group) {
        return group.getId();
    }

    @Override
    protected void setId(DayClassGroup group, Long id) {
        group.setId(id);
    }
}
