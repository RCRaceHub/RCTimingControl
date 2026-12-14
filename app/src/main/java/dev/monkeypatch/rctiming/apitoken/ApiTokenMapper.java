package dev.monkeypatch.rctiming.apitoken;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ApiTokensRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/** Maps an API token between entity and row; MapStruct generates the implementation, which {@link ApiTokenRepository} uses. */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface ApiTokenMapper {

    @Mapping(target = "scopeSet", ignore = true)
    ApiToken toEntity(ApiTokensRecord record);

    /** Copies every column except the id, which the repository handles, into the record. */
    @Mapping(target = "id", ignore = true)
    void toRecord(ApiToken token, @MappingTarget ApiTokensRecord record);
}
