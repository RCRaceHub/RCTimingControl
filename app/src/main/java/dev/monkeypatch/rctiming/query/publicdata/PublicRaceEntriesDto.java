package dev.monkeypatch.rctiming.query.publicdata;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Who is in each race of a meeting still to run, answer of {@code GET /api/v1/public/events/{eventId}/entries} and its
 * {@code /api/ext/v1} twin. Races are in run order, finished ones left out. Names are the public form (#265).
 *
 * @param races the races not yet finished, first to run first
 */
public record PublicRaceEntriesDto(List<RaceEntries> races) {

    /**
     * One race and the entries on its grid.
     *
     * @param raceId       the same id as {@code /events/{eventId}/races}
     * @param entriesFinal false while places are still to be filled, as when a final waits for its bump-ups from the
     *                     final below; true when the list is as it will start
     * @param entries      the entries in grid order, unseeded ones last; withdrawn entries are not listed
     */
    public record RaceEntries(long raceId, boolean entriesFinal, List<Entry> entries) {}

    /**
     * One entry on a race's grid.
     *
     * @param entryId      the entry's id; a driver in two classes has one entry for each
     * @param driverName   the name as the public may see it
     * @param carNumber    the car number for this race, or null when none is set
     * @param transponders every number on the entry (primary, secondary, third, fourth) as it stands now, after any swap
     *                     made on the day. Left out of the answer altogether (not empty) when the caller may not see
     *                     numbers: see {@code docs/data-protection.md}
     * @param gridSlot     the entry's place in the call order of a stagger start, counting from 0, in the same
     *                     order as the list. It can be higher than the entry's place in this list, because a
     *                     withdrawn entry is not listed but keeps its slot: car {@code n} is called at
     *                     {@code n} times the stagger gap. Not a car number or a result
     */
    public record Entry(long entryId, String driverName, String carNumber,
                        @JsonInclude(JsonInclude.Include.NON_NULL) List<String> transponders, int gridSlot) {}
}
