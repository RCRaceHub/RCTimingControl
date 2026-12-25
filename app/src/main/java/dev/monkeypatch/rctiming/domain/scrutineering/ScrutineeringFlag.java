package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.persistence.Identified;
import java.time.Instant;

/**
 * A scrutineering flag (table {@code scrutineering_flags}, #1161): either a failed post-race check waiting for a
 * referee or the race director ({@link ScrutineeringFlagKind#POST_RACE}, with the race it is about) or a recheck an
 * official asked for ({@link ScrutineeringFlagKind#RECHECK}, which blocks the entry's next start). Times are UTC
 * microseconds in the database.
 */
public class ScrutineeringFlag implements Identified {

    private Long id;
    private Long eventId;
    private Long entryId;
    private Long raceId;
    private ScrutineeringFlagKind kind;
    private ScrutineeringFlagStatus status = ScrutineeringFlagStatus.OPEN;
    private String reason;
    private Long raisedBy;
    private Instant raisedAt;
    private Long resolvedBy;
    private Instant resolvedAt;
    private String resolutionNote;

    @Override
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }

    public Long getRaceId() { return raceId; }
    public void setRaceId(Long raceId) { this.raceId = raceId; }

    public ScrutineeringFlagKind getKind() { return kind; }
    public void setKind(ScrutineeringFlagKind kind) { this.kind = kind; }

    public ScrutineeringFlagStatus getStatus() { return status; }
    public void setStatus(ScrutineeringFlagStatus status) { this.status = status; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public Long getRaisedBy() { return raisedBy; }
    public void setRaisedBy(Long raisedBy) { this.raisedBy = raisedBy; }

    public Instant getRaisedAt() { return raisedAt; }
    public void setRaisedAt(Instant raisedAt) { this.raisedAt = raisedAt; }

    public Long getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(Long resolvedBy) { this.resolvedBy = resolvedBy; }

    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }

    public String getResolutionNote() { return resolutionNote; }
    public void setResolutionNote(String resolutionNote) { this.resolutionNote = resolutionNote; }
}
