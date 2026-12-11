package dev.monkeypatch.rctiming.query.boards;

import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;

/**
 * The drivers of a meeting for the Listen page's picker (the driver voice experiment, #1007). Public, so a driver whose
 * name is not shown in full (#265) is left out rather than listed under a stand-in name nobody could pick.
 */
@Service
@ReadTransaction
public class DriverVoiceDriversQuery {

    private final DSLContext dsl;
    private final PublicNames publicNames;

    public DriverVoiceDriversQuery(DSLContext dsl, PublicNames publicNames) {
        this.dsl = dsl;
        this.publicNames = publicNames;
    }

    /**
     * The competitors with an entry at the meeting that is not withdrawn, by name, each with their entries. Empty for
     * an unknown meeting.
     */
    public List<DriverVoiceDriverDto> drivers(long eventId) {
        PublicNames.Snapshot restricted = publicNames.snapshot();
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, List<Long>> entries = new LinkedHashMap<>();
        dsl.select(ENTRIES.ID, ENTRIES.COMPETITOR_ID, COMPETITORS.DISPLAY_NAME)
                .from(ENTRIES)
                .join(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .where(ENTRIES.EVENT_ID.eq(eventId))
                .and(ENTRIES.STATUS.ne(EntryStatus.WITHDRAWN.name()))
                .fetch()
                .forEach(r -> {
                    Long competitorId = r.get(ENTRIES.COMPETITOR_ID);
                    if (competitorId == null || restricted.restricted().containsKey(competitorId)) {
                        return;
                    }
                    names.putIfAbsent(competitorId, r.get(COMPETITORS.DISPLAY_NAME));
                    entries.computeIfAbsent(competitorId, id -> new ArrayList<>()).add(r.get(ENTRIES.ID));
                });
        return names.entrySet().stream()
                .map(e -> new DriverVoiceDriverDto(e.getKey(), e.getValue(), entries.get(e.getKey())))
                .sorted(Comparator.comparing(DriverVoiceDriverDto::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
