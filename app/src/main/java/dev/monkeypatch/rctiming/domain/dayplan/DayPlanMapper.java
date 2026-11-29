package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfigConverter;
import dev.monkeypatch.rctiming.jooq.generated.tables.records.DayClassGroupsRecord;
import dev.monkeypatch.rctiming.jooq.generated.tables.records.DayPlansRecord;
import dev.monkeypatch.rctiming.jooq.generated.tables.records.DaySpansRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/**
 * Maps the day plan entities between entity and row; MapStruct generates the implementation, which the day plan
 * repositories use. The 0/1 columns become booleans and the rules column is JSON text.
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface DayPlanMapper {

    RaceFormatConfigConverter RULES = new RaceFormatConfigConverter();

    DayPlan toEntity(DayPlansRecord record);

    @Mapping(target = "id", ignore = true)
    void toRecord(DayPlan plan, @MappingTarget DayPlansRecord record);

    DaySpan toEntity(DaySpansRecord record);

    @Mapping(target = "id", ignore = true)
    void toRecord(DaySpan span, @MappingTarget DaySpansRecord record);

    @Mapping(source = "rulesConfig", target = "rules")
    DayClassGroup toEntity(DayClassGroupsRecord record);

    @Mapping(target = "id", ignore = true)
    @Mapping(source = "rules", target = "rulesConfig")
    void toRecord(DayClassGroup group, @MappingTarget DayClassGroupsRecord record);

    default boolean flag(Integer value) {
        return value != null && value != 0;
    }

    default Integer flag(boolean value) {
        return value ? 1 : 0;
    }

    default SpanType spanType(String value) {
        return value == null ? null : SpanType.valueOf(value);
    }

    default String spanType(SpanType value) {
        return value == null ? null : value.name();
    }

    default RaceFormatConfig rules(String json) {
        return RULES.convertToEntityAttribute(json);
    }

    default String rules(RaceFormatConfig config) {
        return RULES.convertToDatabaseColumn(config);
    }
}
