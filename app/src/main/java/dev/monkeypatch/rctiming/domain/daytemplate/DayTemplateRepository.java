package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.DayTemplatesRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.DayTemplates.DAY_TEMPLATES;

/** Repository for {@link DayTemplate} ({@code day_templates}); the body is converted with {@link DayTemplateBodyConverter}. */
@Repository
public class DayTemplateRepository extends JooqRepository<DayTemplate, DayTemplatesRecord> {

    static final DayTemplateBodyConverter BODY = new DayTemplateBodyConverter();

    private static final DayTemplateMapper MAPPER = Mappers.getMapper(DayTemplateMapper.class);

    public DayTemplateRepository(DSLContext dsl) {
        super(dsl, DAY_TEMPLATES, DAY_TEMPLATES.ID);
    }

    @Override
    protected String entityName() {
        return "Day template";
    }

    /** Every template, by name. */
    public List<DayTemplate> findAllOrderByName() {
        return findWhere(DSL.trueCondition(), DSL.lower(DAY_TEMPLATES.NAME).asc());
    }

    /** The template with this name, ignoring case. */
    public Optional<DayTemplate> findByNameIgnoreCase(String name) {
        return findWhere(DSL.lower(DAY_TEMPLATES.NAME).eq(name.toLowerCase(Locale.ROOT)), DAY_TEMPLATES.ID.asc())
                .stream().findFirst();
    }

    @Override
    protected DayTemplate toEntity(DayTemplatesRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(DayTemplate t, DayTemplatesRecord r) {
        MAPPER.toRecord(t, r);
    }

    /** The creation time is set once, on insert. */
    @Override
    protected List<Field<?>> insertOnly() {
        return List.of(DAY_TEMPLATES.CREATED_AT);
    }

    @Override
    protected Long idOf(DayTemplate t) {
        return t.getId();
    }

    @Override
    protected void setId(DayTemplate t, Long id) {
        t.setId(id);
    }
}
