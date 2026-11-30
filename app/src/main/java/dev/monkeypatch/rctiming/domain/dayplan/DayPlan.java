package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.persistence.InsertOnlyCreatedAt;
import dev.monkeypatch.rctiming.persistence.UpdatedAt;

import java.time.Instant;

/**
 * One day of an event's plan (table {@code day_plans}, #870): the day number, an optional calendar date and the
 * minute of the day the first span starts. A one-day event has one plan. Its spans are {@link DaySpan}s.
 */
public class DayPlan implements InsertOnlyCreatedAt, UpdatedAt, Identified {

    private Long id;
    private Long eventId;
    private Integer dayNumber;
    /** ISO date text, or null when the plan is not tied to a date. */
    private String planDate;
    /** Minutes after midnight the day starts, for example 540 for 09:00. */
    private Integer startMinute;
    private Instant createdAt;
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getEventId() { return eventId; }
    public void setEventId(Long eventId) { this.eventId = eventId; }

    public Integer getDayNumber() { return dayNumber; }
    public void setDayNumber(Integer dayNumber) { this.dayNumber = dayNumber; }

    public String getPlanDate() { return planDate; }
    public void setPlanDate(String planDate) { this.planDate = planDate; }

    public Integer getStartMinute() { return startMinute; }
    public void setStartMinute(Integer startMinute) { this.startMinute = startMinute; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
