package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.DayTemplatesRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/** Maps a day template between entity and row; MapStruct generates the implementation {@link DayTemplateRepository} uses. */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface DayTemplateMapper {

    DayTemplate toEntity(DayTemplatesRecord record);

    /** Copies every column except the id, which the repository handles, into the record. */
    @Mapping(target = "id", ignore = true)
    void toRecord(DayTemplate template, @MappingTarget DayTemplatesRecord record);

    /** Used by MapStruct for the JSON column. */
    default DayTemplateBody body(String json) {
        return DayTemplateRepository.BODY.convertToEntityAttribute(json);
    }

    default String body(DayTemplateBody body) {
        return DayTemplateRepository.BODY.convertToDatabaseColumn(body);
    }
}
