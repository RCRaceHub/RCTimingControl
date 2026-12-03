package dev.monkeypatch.rctiming.domain.daytemplate;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.persistence.InsertOnlyCreatedAt;
import dev.monkeypatch.rctiming.persistence.UpdatedAt;

import java.time.Instant;

/**
 * A club's saved day plan (table {@code day_templates}, #871) that a new event's plan can start from. A template is
 * only a starting point: applying it copies it into the event, so changing or deleting a template does not touch plans
 * already made from it. Names are unique across the club.
 */
public class DayTemplate implements InsertOnlyCreatedAt, UpdatedAt, Identified {

    private Long id;
    private String name;
    private String description;
    private DayTemplateBody body;
    private Instant createdAt;
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public DayTemplateBody getBody() { return body; }
    public void setBody(DayTemplateBody body) { this.body = body; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
