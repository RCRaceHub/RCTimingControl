package dev.monkeypatch.rctiming.domain.racehub;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.RacehubDayTemplateLinksRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/** Maps a day template link between entity and row; MapStruct generates the implementation the repository uses. */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface RaceHubDayTemplateLinkMapper {

    RaceHubDayTemplateLink toEntity(RacehubDayTemplateLinksRecord record);

    /** Copies every column except the id, which the repository handles, into the record. */
    @Mapping(target = "id", ignore = true)
    void toRecord(RaceHubDayTemplateLink link, @MappingTarget RacehubDayTemplateLinksRecord record);
}
