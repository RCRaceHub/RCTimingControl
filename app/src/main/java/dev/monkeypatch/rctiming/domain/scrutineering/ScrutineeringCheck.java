package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.persistence.Identified;

import java.time.Instant;

/**
 * One scrutineer's pass or fail of one checklist item for one entry (table {@code scrutineering_checks}), recorded
 * in the window of {@code raceId}. Checks are only ever added, never edited or deleted, so a recheck is a new row and
 * the history stays with the event. {@code checkedAt} is UTC microseconds in the database.
 */
public class ScrutineeringCheck implements Identified {

    private Long id;
    private Long itemId;
    private Long entryId;
    private Long raceId;
    private ScrutineeringResult result;
    private boolean postRace;
    private String note;
    private Long checkedBy;
    private Instant checkedAt;

    @Override
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }

    public Long getRaceId() { return raceId; }
    public void setRaceId(Long raceId) { this.raceId = raceId; }

    public ScrutineeringResult getResult() { return result; }
    public void setResult(ScrutineeringResult result) { this.result = result; }

    public boolean isPostRace() { return postRace; }
    public void setPostRace(boolean postRace) { this.postRace = postRace; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public Long getCheckedBy() { return checkedBy; }
    public void setCheckedBy(Long checkedBy) { this.checkedBy = checkedBy; }

    public Instant getCheckedAt() { return checkedAt; }
    public void setCheckedAt(Instant checkedAt) { this.checkedAt = checkedAt; }
}
