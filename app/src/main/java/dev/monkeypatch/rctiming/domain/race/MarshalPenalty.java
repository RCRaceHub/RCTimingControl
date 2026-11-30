package dev.monkeypatch.rctiming.domain.race;


import dev.monkeypatch.rctiming.persistence.Identified;

import java.time.Instant;

/**
 * A penalty applied for a {@link MarshalAbsence} (table {@code marshal_penalties}). {@code kind} says what it costs the
 * driver (see {@link MarshalPenaltyKind}); it is worked out when results are scored, not when it is applied.
 */
public class MarshalPenalty implements Identified {

    private Long id;

    private Long absenceId;

    private Long entryId;

    private Long eventId;

    private Long appliedBy;

    private Instant appliedAt;

    private String notes;

    private MarshalPenaltyKind kind = MarshalPenaltyKind.QUALIFYING_SCORE;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getAbsenceId() { return absenceId; }
    public void setAbsenceId(Long absenceId) { this.absenceId = absenceId; }

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }

    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }

    public Long getAppliedBy() { return appliedBy; }
    public void setAppliedBy(Long appliedBy) { this.appliedBy = appliedBy; }

    public Instant getAppliedAt() { return appliedAt; }
    public void setAppliedAt(Instant appliedAt) { this.appliedAt = appliedAt; }

    public MarshalPenaltyKind getKind() { return kind; }
    public void setKind(MarshalPenaltyKind kind) { this.kind = kind; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
