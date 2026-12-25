package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.persistence.Identified;

/**
 * One line of a scrutineering checklist (table {@code scrutineering_items}). It belongs to a racing class (the club's
 * template, {@code racingClassId} set) or to an event class (the event's own copy, {@code eventClassId} set); exactly
 * one of the two is set. {@code limitText} is shown to the scrutineer as text and nothing is measured.
 */
public class ScrutineeringItem implements Identified {

    private Long id;
    private Long racingClassId;
    private Long eventClassId;
    private String name;
    private String limitText;
    private ScrutineeringApplies applies = ScrutineeringApplies.ALL;
    private int randomPercent = 10;
    private ScrutineeringCarryOver carryOver = ScrutineeringCarryOver.EVERY_HEAT;
    private boolean postRace;
    private int sortOrder;

    @Override
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getRacingClassId() { return racingClassId; }
    public void setRacingClassId(Long racingClassId) { this.racingClassId = racingClassId; }

    public Long getEventClassId() { return eventClassId; }
    public void setEventClassId(Long eventClassId) { this.eventClassId = eventClassId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getLimitText() { return limitText; }
    public void setLimitText(String limitText) { this.limitText = limitText; }

    public ScrutineeringApplies getApplies() { return applies; }
    public void setApplies(ScrutineeringApplies applies) { this.applies = applies; }

    public int getRandomPercent() { return randomPercent; }
    public void setRandomPercent(int randomPercent) { this.randomPercent = randomPercent; }

    public ScrutineeringCarryOver getCarryOver() { return carryOver; }
    public void setCarryOver(ScrutineeringCarryOver carryOver) { this.carryOver = carryOver; }

    public boolean isPostRace() { return postRace; }
    public void setPostRace(boolean postRace) { this.postRace = postRace; }

    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
}
