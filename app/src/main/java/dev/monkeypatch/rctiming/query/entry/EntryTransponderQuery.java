package dev.monkeypatch.rctiming.query.entry;

import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.monkeypatch.rctiming.jooq.generated.tables.EntryTransponders.ENTRY_TRANSPONDERS;

/**
 * The transponder numbers of entries, read from {@code entry_transponders} (#1177) for the read-side queries that
 * list entries. One query for a whole batch of entries. Read only, on the read pool.
 */
@Component
@ReadTransaction
public class EntryTransponderQuery {

    private final DSLContext dsl;

    public EntryTransponderQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /**
     * Each entry's numbers by slot: index 0 the primary, 1 the secondary, and so on, with null where a slot is
     * empty. An entry with none has no key.
     */
    public Map<Long, List<String>> slotsByEntry(Collection<Long> entryIds) {
        Map<Long, List<String>> byEntry = new HashMap<>();
        if (entryIds.isEmpty()) {
            return byEntry;
        }
        dsl.select(ENTRY_TRANSPONDERS.ENTRY_ID, ENTRY_TRANSPONDERS.POSITION, ENTRY_TRANSPONDERS.TRANSPONDER_NUMBER)
                .from(ENTRY_TRANSPONDERS)
                .where(ENTRY_TRANSPONDERS.ENTRY_ID.in(entryIds))
                .orderBy(ENTRY_TRANSPONDERS.ENTRY_ID, ENTRY_TRANSPONDERS.POSITION)
                .forEach(r -> {
                    List<String> slots = byEntry.computeIfAbsent(r.get(ENTRY_TRANSPONDERS.ENTRY_ID), k -> new ArrayList<>());
                    int index = r.get(ENTRY_TRANSPONDERS.POSITION) - 1;
                    while (slots.size() <= index) {
                        slots.add(null);
                    }
                    slots.set(index, r.get(ENTRY_TRANSPONDERS.TRANSPONDER_NUMBER));
                });
        return byEntry;
    }

    /** The number in the slot (0-based), or null when the slots list is null, short or the slot is empty. */
    public static String slot(List<String> slots, int index) {
        return slots == null || index >= slots.size() ? null : slots.get(index);
    }

    /** Every number in the slots, in order, without the empty slots; empty for null. */
    public static List<String> numbers(List<String> slots) {
        return slots == null ? List.of() : slots.stream().filter(n -> n != null && !n.isBlank()).toList();
    }
}
