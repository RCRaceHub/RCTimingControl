package dev.monkeypatch.rctiming.resultsexport;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.persistence.InsertOnlyCreatedAt;
import java.time.Instant;

/**
 * A results export waiting to go to RaceHub, or already sent (#27). Maps to the {@code results_outbox} table; the
 * rules for how its status moves are in {@link ResultsOutboxRepository}.
 */
public class ResultsOutboxItem implements InsertOnlyCreatedAt, Identified {

    private Long id;

    private Long eventId;

    private long revision;

    private ExportReason reason;

    /** The Results Export v1 JSON, exactly as it is sent. */
    private String payload;

    private OutboxStatus status = OutboxStatus.QUEUED;

    /** How many sends have been tried, successful or not. */
    private int attempts;

    /** When {@link ResultsSender} may next try this export; only meaningful while it is waiting to go. */
    private Instant nextAttemptAt;

    /** What went wrong on the last failed attempt, shown to admins; cleared once it is sent. */
    private String lastError;

    private Instant createdAt;

    private Instant sentAt;

    /**
     * Queued by an official's Re-upload. If RaceHub then ignores it for holding a revision at or above it, the
     * event is queued again above RaceHub's revision; an export that is not forced is left failed for an official
     * to decide.
     */
    private boolean forced;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }

    public long getRevision() { return revision; }
    public void setRevision(long revision) { this.revision = revision; }

    public ExportReason getReason() { return reason; }
    public void setReason(ExportReason reason) { this.reason = reason; }

    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }

    public OutboxStatus getStatus() { return status; }
    public void setStatus(OutboxStatus status) { this.status = status; }

    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }

    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public void setNextAttemptAt(Instant nextAttemptAt) { this.nextAttemptAt = nextAttemptAt; }

    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public boolean isForced() { return forced; }
    public void setForced(boolean forced) { this.forced = forced; }

    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
}
