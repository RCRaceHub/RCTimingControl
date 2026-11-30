package dev.monkeypatch.rctiming.domain.racehub;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.persistence.CreatedAt;
import dev.monkeypatch.rctiming.persistence.UpdatedAt;
import java.time.Instant;

/**
 * Links a race format of the club's RaceHub to one of the club's day templates, once for the whole club (table
 * {@code racehub_day_template_links}, #871). The key is the id RaceHub sends as the entry export's
 * {@code event.race_format_id}. Beside {@link RaceHubFormatLink}, which links to a format template, an event imported with a
 * linked format is offered that day template as its plan.
 */
public class RaceHubDayTemplateLink implements CreatedAt, UpdatedAt, Identified {

    private Long id;
    private String formatKey;
    private Long dayTemplateId;
    private Instant createdAt;
    private Instant updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getFormatKey() { return formatKey; }
    public void setFormatKey(String formatKey) { this.formatKey = formatKey; }

    public Long getDayTemplateId() { return dayTemplateId; }
    public void setDayTemplateId(Long dayTemplateId) { this.dayTemplateId = dayTemplateId; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
