package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ScrutineeringItemsRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/** Maps a scrutineering item between entity and row; MapStruct generates the implementation its repository uses. */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface ScrutineeringItemMapper {

    ScrutineeringItem toEntity(ScrutineeringItemsRecord record);

    /** Copies every column except the id, which the repository handles, into the record. */
    @Mapping(target = "id", ignore = true)
    void toRecord(ScrutineeringItem entity, @MappingTarget ScrutineeringItemsRecord record);
}
