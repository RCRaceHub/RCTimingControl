package dev.monkeypatch.rctiming.domain.entry;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.EntriesRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/**
 * Maps an entry between entity and row; MapStruct generates the implementation, which
 * {@link EntryRepository} uses.
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface EntryMapper {

    @Mapping(target = "transponderNumberSnapshot", source = "transponderNumber")
    @Mapping(target = "slots", ignore = true)
    @Mapping(target = "secondaryTransponderNumber", ignore = true)
    @Mapping(target = "thirdTransponderNumber", ignore = true)
    @Mapping(target = "fourthTransponderNumber", ignore = true)
    Entry toEntity(EntriesRecord record);

    /**
     * Copies every column except the id, which the repository handles, into the record. An entry with no primary
     * transponder (a booking, CSV line or walk-in without one yet) writes an empty string, because
     * {@code entries.transponder_number} is {@code NOT NULL}; reading it back gives a null primary again.
     */
    @Mapping(target = "transponderNumber", source = "transponderNumberSnapshot", defaultValue = "")
    @Mapping(target = "id", ignore = true)
    void toRecord(Entry e, @MappingTarget EntriesRecord record);
}
