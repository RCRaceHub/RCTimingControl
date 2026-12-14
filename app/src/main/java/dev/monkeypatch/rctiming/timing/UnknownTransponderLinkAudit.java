package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.persistence.Identified;

import java.time.Instant;

/**
 * Record of a retroactive transponder link (TIMING-08): who linked which unknown transponder number to which
 * entry in which race. Maps to the {@code unknown_transponder_link} table.
 */
public class UnknownTransponderLinkAudit implements Identified {

    private Long id;

    private Long raceId;

    private String transponderNumber;

    private Long entryId;

    private Long linkedByUserId;

    private Instant linkedAt;

    public UnknownTransponderLinkAudit() {}
                                       
                                       /** A new audit row, stamped with {@code linkedAt} from the caller's injected clock. */
                                       public UnknownTransponderLinkAudit(Long raceId, String transponderNumber,
                                       Long entryId, Long linkedByUserId, Instant linkedAt) {
        this.raceId = raceId;
        this.transponderNumber = transponderNumber;
        this.entryId = entryId;
        this.linkedByUserId = linkedByUserId;
        this.linkedAt = linkedAt;
    }

    /** For the repository: an audit row as stored. */
    UnknownTransponderLinkAudit(Long id, Long raceId, String transponderNumber, Long entryId,
                                Long linkedByUserId, Instant linkedAt) {
        this(raceId, transponderNumber, entryId, linkedByUserId, linkedAt);
        this.id = id;
        this.linkedAt = linkedAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRaceId() { return raceId; }
    public String getTransponderNumber() { return transponderNumber; }
    public Long getEntryId() { return entryId; }
    public Long getLinkedByUserId() { return linkedByUserId; }
    public Instant getLinkedAt() { return linkedAt; }
}
