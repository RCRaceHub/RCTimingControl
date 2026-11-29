package dev.monkeypatch.rctiming.domain.racehub;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.RacehubDayTemplateLinksRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.RacehubDayTemplateLinks.RACEHUB_DAY_TEMPLATE_LINKS;

/** Repository for {@link RaceHubDayTemplateLink} ({@code racehub_day_template_links}). */
@Repository
public class RaceHubDayTemplateLinkRepository
        extends JooqRepository<RaceHubDayTemplateLink, RacehubDayTemplateLinksRecord> {

    private static final RaceHubDayTemplateLinkMapper MAPPER = Mappers.getMapper(RaceHubDayTemplateLinkMapper.class);

    public RaceHubDayTemplateLinkRepository(DSLContext dsl) {
        super(dsl, RACEHUB_DAY_TEMPLATE_LINKS, RACEHUB_DAY_TEMPLATE_LINKS.ID);
    }

    @Override
    protected String entityName() {
        return "RaceHub day template link";
    }

    /** The club's link for this format key, if one was made. */
    public Optional<RaceHubDayTemplateLink> findByFormatKey(String formatKey) {
        return findWhere(RACEHUB_DAY_TEMPLATE_LINKS.FORMAT_KEY.eq(formatKey), RACEHUB_DAY_TEMPLATE_LINKS.ID.asc())
                .stream().findFirst();
    }

    /** Every link, ordered by format key. */
    public List<RaceHubDayTemplateLink> findAllOrderByFormatKey() {
        return findWhere(DSL.trueCondition(), RACEHUB_DAY_TEMPLATE_LINKS.FORMAT_KEY.asc());
    }

    @Override
    protected RaceHubDayTemplateLink toEntity(RacehubDayTemplateLinksRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(RaceHubDayTemplateLink l, RacehubDayTemplateLinksRecord r) {
        MAPPER.toRecord(l, r);
    }

    @Override
    protected Long idOf(RaceHubDayTemplateLink l) {
        return l.getId();
    }

    @Override
    protected void setId(RaceHubDayTemplateLink l, Long id) {
        l.setId(id);
    }
}
