package dev.monkeypatch.rctiming.domain.race;

import dev.monkeypatch.rctiming.persistence.Identified;

import java.time.Instant;

/**
 * One lap of a finished heat that an official split in two because the decoder missed a crossing (table
 * {@code lap_splits}, #956). {@code lapNumber} is the lap's number in the timed result, which a later split of another
 * lap does not change. {@code firstPartMs} is the length of the first new lap, and the second takes
 * {@code originalLapMs - firstPartMs}, so the car's total time is unchanged. The two new laps are estimates and do not
 * count for best lap. {@code actingUserName} is kept as text so the row still reads right if the official is renamed.
 */
public class LapSplit implements Identified {

    private Long id;
    private Long raceId;
    private Long entryId;
    private int lapNumber;
    private long firstPartMs;
    private long originalLapMs;
    private String reason = "";
    private Long actingUserId;
    private String actingUserName;
    private Instant splitAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getRaceId() { return raceId; }
    public void setRaceId(Long raceId) { this.raceId = raceId; }

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }

    public int getLapNumber() { return lapNumber; }
    public void setLapNumber(int lapNumber) { this.lapNumber = lapNumber; }

    public long getFirstPartMs() { return firstPartMs; }
    public void setFirstPartMs(long firstPartMs) { this.firstPartMs = firstPartMs; }

    public long getOriginalLapMs() { return originalLapMs; }
    public void setOriginalLapMs(long originalLapMs) { this.originalLapMs = originalLapMs; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public Long getActingUserId() { return actingUserId; }
    public void setActingUserId(Long actingUserId) { this.actingUserId = actingUserId; }

    public String getActingUserName() { return actingUserName; }
    public void setActingUserName(String actingUserName) { this.actingUserName = actingUserName; }

    public Instant getSplitAt() { return splitAt; }
    public void setSplitAt(Instant splitAt) { this.splitAt = splitAt; }
}
