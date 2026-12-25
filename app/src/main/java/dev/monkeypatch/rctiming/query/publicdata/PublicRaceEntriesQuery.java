package dev.monkeypatch.rctiming.query.publicdata;

import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import dev.monkeypatch.rctiming.query.RunOrderSort;
import dev.monkeypatch.rctiming.query.entry.EntryTransponderQuery;
import org.jooq.DSLContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Races.RACES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Rounds.ROUNDS;

/**
 * jOOQ read side of the entries-by-race list for outside tools: who is on the grid of every race of a meeting
 * that has not finished, with the transponder numbers each entry holds now. It returns the full names and numbers
 * untouched; {@link PublicDataService} applies public names and decides who may see the numbers. Runs on a request
 * thread in one read snapshot, so the races and their entries agree with each other.
 */
@Component
@ReadTransaction
public class PublicRaceEntriesQuery {

    /**
     * An entry on a race's grid, before any privacy rule is applied. {@code gridSlot} is its place in the call order
     * of a stagger start counting from 0, withdrawn entries included.
     */
    public record Row(long entryId, Long competitorId, String driverName, String carNumber, List<String> transponders,
                      int gridSlot) {}

    /** A race still to finish with its grid; {@code entriesFinal} is false while bump-up places are open. */
    public record RaceRows(long raceId, boolean entriesFinal, List<Row> rows) {}

    private record RaceInfo(long raceId, long eventClassId, String status, String finalLetter, Integer finalsRound,
                            int bumpSlots) {}

    private final DSLContext dsl;
    private final EntryTransponderQuery transponders;

    public PublicRaceEntriesQuery(DSLContext dsl, EntryTransponderQuery transponders) {
        this.dsl = dsl;
        this.transponders = transponders;
    }

    /**
     * The races of an event that are not finished (so one on the grid, running or stopped is listed), in run order, each with its non-withdrawn entries in grid order
     * (unseeded last). An abandoned race counts as finished. The caller has already checked the event exists and is
     * not a draft.
     *
     * <p>A race's list is not final while it takes bump-ups ({@code bump_slots} above the number already moved in)
     * and a lower final of the same class and round, the zombie round for the top final, has not finished: the
     * drivers who move up are not known until it does, the same test the pre-race marshal list uses.
     */
    public List<RaceRows> forEvent(long eventId) {
        List<RaceInfo> all = dsl.select(RACES.ID, RACES.EVENT_CLASS_ID, RACES.STATUS, RACES.FINAL_LETTER,
                        RACES.FINALS_ROUND, RACES.BUMP_SLOTS)
                .from(RACES)
                .join(ROUNDS).on(ROUNDS.ID.eq(RACES.ROUND_ID))
                .where(ROUNDS.EVENT_ID.eq(eventId))
                .orderBy(RunOrderSort.ascending())
                .fetch(r -> new RaceInfo(r.get(RACES.ID), r.get(RACES.EVENT_CLASS_ID), r.get(RACES.STATUS),
                        r.get(RACES.FINAL_LETTER), r.get(RACES.FINALS_ROUND), r.get(RACES.BUMP_SLOTS)));
        List<RaceInfo> open = all.stream().filter(r -> !RaceStatus.FINISHED.name().equals(r.status())).toList();
        if (open.isEmpty()) {
            return List.of();
        }
        List<Long> raceIds = open.stream().map(RaceInfo::raceId).toList();

        Map<Long, List<String>> transponderSlots = transponders.slotsByEntry(dsl.select(RACE_ENTRIES.ENTRY_ID)
                .from(RACE_ENTRIES).where(RACE_ENTRIES.RACE_ID.in(raceIds)).fetch(RACE_ENTRIES.ENTRY_ID));
        Map<Long, List<Row>> rows = new HashMap<>();
        Map<Long, Integer> bumped = new HashMap<>();
        Map<Long, Integer> slots = new HashMap<>();
        dsl.select(RACE_ENTRIES.RACE_ID, RACE_ENTRIES.ENTRY_ID, RACE_ENTRIES.CAR_NUMBER, RACE_ENTRIES.BUMPED,
                        ENTRIES.COMPETITOR_ID, ENTRIES.STATUS, COMPETITORS.DISPLAY_NAME)
                .from(RACE_ENTRIES)
                .join(ENTRIES).on(ENTRIES.ID.eq(RACE_ENTRIES.ENTRY_ID))
                .leftJoin(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .where(RACE_ENTRIES.RACE_ID.in(raceIds))
                .orderBy(RACE_ENTRIES.RACE_ID, RACE_ENTRIES.GRID_POSITION.asc().nullsLast(), ENTRIES.ID.asc())
                .forEach(r -> {
                    long raceId = r.get(RACE_ENTRIES.RACE_ID);
                    // The place in the call order of a stagger start, which counts withdrawn entries too: they keep
                    // their slot, so the listed entries must not be renumbered
                    int slot = slots.merge(raceId, 1, Integer::sum) - 1;
                    // Counted before the withdrawn check: a withdrawn driver who bumped up still filled that place
                    if (Boolean.TRUE.equals(r.get(RACE_ENTRIES.BUMPED))) {
                        bumped.merge(raceId, 1, Integer::sum);
                    }
                    if (EntryStatus.WITHDRAWN.name().equals(r.get(ENTRIES.STATUS))) {
                        return;
                    }
                    List<String> numbers = new ArrayList<>();
                    for (String n : EntryTransponderQuery.numbers(transponderSlots.get(r.get(RACE_ENTRIES.ENTRY_ID)))) {
                        String cleaned = clean(n);
                        if (!cleaned.isEmpty() && !numbers.contains(cleaned)) {
                            numbers.add(cleaned);
                        }
                    }
                    Integer car = r.get(RACE_ENTRIES.CAR_NUMBER);
                    rows.computeIfAbsent(raceId, k -> new ArrayList<>()).add(new Row(r.get(RACE_ENTRIES.ENTRY_ID),
                            r.get(ENTRIES.COMPETITOR_ID),
                            r.get(COMPETITORS.DISPLAY_NAME) == null ? "Unknown" : r.get(COMPETITORS.DISPLAY_NAME),
                            car == null ? null : String.valueOf(car), List.copyOf(numbers), slot));
                });

        List<RaceRows> out = new ArrayList<>();
        for (RaceInfo race : open) {
            boolean waiting = race.bumpSlots() > bumped.getOrDefault(race.raceId(), 0) && lowerFinalOpen(all, race);
            out.add(new RaceRows(race.raceId(), !waiting, rows.getOrDefault(race.raceId(), List.of())));
        }
        return out;
    }

    private static String clean(String number) {
        return number == null ? "" : number.trim();
    }

    /** Whether a final below {@code race} (same class and round of finals) has still to finish, so its bump-ups are not known. */
    private static boolean lowerFinalOpen(List<RaceInfo> all, RaceInfo race) {
        if (race.finalLetter() == null) {
            return false;
        }
        return all.stream().anyMatch(other -> other.eventClassId() == race.eventClassId()
                && other.finalLetter() != null
                && other.finalLetter().compareTo(race.finalLetter()) > 0
                // the zombie round (Z) feeds only the top final, never a B or C
                && (!"Z".equals(other.finalLetter()) || "A".equals(race.finalLetter()))
                && Objects.equals(other.finalsRound(), race.finalsRound())
                && !RaceStatus.FINISHED.name().equals(other.status()));
    }
}
