package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ScrutineeringFlagsRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/** Maps a scrutineering flag between entity and row; MapStruct generates the implementation its repository uses. */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface ScrutineeringFlagMapper {

    ScrutineeringFlag toEntity(ScrutineeringFlagsRecord record);

    /** Copies every column except the id, which the repository handles, into the record. */
    @Mapping(target = "id", ignore = true)
    void toRecord(ScrutineeringFlag entity, @MappingTarget ScrutineeringFlagsRecord record);
}
