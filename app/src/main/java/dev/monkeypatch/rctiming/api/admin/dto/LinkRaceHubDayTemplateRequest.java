package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /api/v1/admin/racehub/day-template-links}: a RaceHub race format id and the day template to start
 * its meetings' plans from. A null {@code dayTemplateId} removes the link.
 */
public record LinkRaceHubDayTemplateRequest(@NotBlank @Size(max = 150) String formatId, Long dayTemplateId) {
}
