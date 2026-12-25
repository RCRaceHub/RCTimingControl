package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.persistence.Identified;

/** An entry picked for a random checklist item in one round (table {@code scrutineering_picks}). */
public class ScrutineeringPick implements Identified {

    private Long id;
    private Long roundId;
    private Long itemId;
    private Long entryId;

    @Override
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getRoundId() { return roundId; }
    public void setRoundId(Long roundId) { this.roundId = roundId; }

    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }
}
