package dev.monkeypatch.rctiming.domain.entry;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.persistence.UpdatedAt;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One driver's entry in one class of one event (table {@code entries}); it points at a {@link
 * dev.monkeypatch.rctiming.domain.competitor.Competitor} and carries the transponder numbers they race with in this
 * event. Entries come from the RaceHub import, the RC-Timing CSV import or are added as walk-ins.
 *
 * A competitor can hold only one active (not withdrawn) entry per event class, which the database enforces with a
 * unique index. A withdrawn entry is kept, never deleted. {@code externalSource}, {@code externalEntryId} and {@code
 * externalEntryVersion} identify an imported entry so a re-import updates it; all three are null for a walk-in.
 */
public class Entry implements UpdatedAt, Identified {

    private Long id;

    /** The driver this entry is for. Required on every new entry (L4, #12). */
    private Long competitorId;
    private Long eventId;
    private Long eventClassId;

    /**
     * Every transponder the entry races on, by slot: index 0 is the primary (also the entries.transponder_number column),
     * 1 the secondary, 2 and 3 the extras that came first, then as many more as it needs (#1177). A slot may be null
     * when an earlier one was removed while a later one stays. Stored in {@code entry_transponders}; laps from any
     * number count.
     */
    private final List<String> slots = new ArrayList<>();

    private EntryStatus status = EntryStatus.PENDING;
    private Instant submittedAt;
    private Instant confirmedAt;
    private Instant withdrawnAt;
    private Instant updatedAt;

    /** Where the entry was imported from (RACEHUB), or null for entries made here (L7). */
    private String externalSource;
    private String externalEntryId;

    /** The source's entry_version last applied. Only a higher version changes the entry. */
    private Long externalEntryVersion;

    /** RaceHub's race_day_status (NOT_ARRIVED / ARRIVED). Read-only here; set only by import. */
    private String racehubArrival;

    /**
     * The imported file's number for a transponder swapped on the day, when it differs from the number kept (#50).
     * Null when there is no difference.
     */
    private String importedTransponderNumber;
    private String importedSecondaryTransponderNumber;

    /** The club class id (RaceHub club_class_id) this entry was booked in, sent back with its results (#27). Null for walk-ins. */
    private String racehubClubClassId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getCompetitorId() { return competitorId; }
    public void setCompetitorId(Long competitorId) { this.competitorId = competitorId; }

    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }

    public Long getEventClassId() { return eventClassId; }
    public void setEventClassId(Long eventClassId) { this.eventClassId = eventClassId; }

    public String getTransponderNumberSnapshot() { return slot(0); }
    public void setTransponderNumberSnapshot(String number) { setSlot(0, number); }

    public String getSecondaryTransponderNumber() { return slot(1); }
    public void setSecondaryTransponderNumber(String number) { setSlot(1, number); }

    public String getThirdTransponderNumber() { return slot(2); }
    public void setThirdTransponderNumber(String number) { setSlot(2, number); }

    public String getFourthTransponderNumber() { return slot(3); }
    public void setFourthTransponderNumber(String number) { setSlot(3, number); }

    /** The number in the 0-based slot, or null when the slot is empty or beyond the last. */
    public String slot(int index) {
        String number = index < slots.size() ? slots.get(index) : null;
        return number == null || number.isBlank() ? null : number;
    }

    /**
     * Puts the number in the 0-based slot, growing the list as needed; null or blank empties the slot. Trailing
     * empty slots are dropped.
     */
    public void setSlot(int index, String number) {
        while (slots.size() <= index) {
            slots.add(null);
        }
        slots.set(index, number == null || number.isBlank() ? null : number.trim());
        while (!slots.isEmpty() && slots.get(slots.size() - 1) == null) {
            slots.remove(slots.size() - 1);
        }
    }

    /** Replaces every slot with these numbers, in order (nulls and blanks leave a slot empty). */
    public void setSlots(List<String> numbers) {
        slots.clear();
        for (int i = 0; i < numbers.size(); i++) {
            setSlot(i, numbers.get(i));
        }
    }

    /** The slots in order, null where one is empty, as saved to {@code entry_transponders}. */
    public List<String> slots() {
        return Collections.unmodifiableList(slots);
    }

    /** Every transponder number this entry races on, primary first, without the empty slots. */
    public List<String> allTransponderNumbers() {
        List<String> numbers = new ArrayList<>(slots.size());
        for (String n : slots) {
            if (n != null && !n.isBlank()) {
                numbers.add(n);
            }
        }
        return numbers;
    }

    /** True when {@code number} is any of this entry's transponders. */
    public boolean hasTransponder(String number) {
        return number != null && allTransponderNumbers().contains(number);
    }

    public EntryStatus getStatus() { return status; }
    public void setStatus(EntryStatus status) { this.status = status; }

    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant submittedAt) { this.submittedAt = submittedAt; }

    public Instant getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }

    public Instant getWithdrawnAt() { return withdrawnAt; }
    public void setWithdrawnAt(Instant withdrawnAt) { this.withdrawnAt = withdrawnAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public String getExternalSource() { return externalSource; }
    public void setExternalSource(String externalSource) { this.externalSource = externalSource; }

    public String getExternalEntryId() { return externalEntryId; }
    public void setExternalEntryId(String externalEntryId) { this.externalEntryId = externalEntryId; }

    public Long getExternalEntryVersion() { return externalEntryVersion; }
    public void setExternalEntryVersion(Long externalEntryVersion) { this.externalEntryVersion = externalEntryVersion; }

    public String getRacehubArrival() { return racehubArrival; }
    public void setRacehubArrival(String racehubArrival) { this.racehubArrival = racehubArrival; }

    public String getImportedTransponderNumber() { return importedTransponderNumber; }
    public void setImportedTransponderNumber(String importedTransponderNumber) { this.importedTransponderNumber = importedTransponderNumber; }

    public String getImportedSecondaryTransponderNumber() { return importedSecondaryTransponderNumber; }
    public void setImportedSecondaryTransponderNumber(String importedSecondaryTransponderNumber) {
        this.importedSecondaryTransponderNumber = importedSecondaryTransponderNumber;
    }

    public String getRacehubClubClassId() { return racehubClubClassId; }
    public void setRacehubClubClassId(String racehubClubClassId) { this.racehubClubClassId = racehubClubClassId; }

}
