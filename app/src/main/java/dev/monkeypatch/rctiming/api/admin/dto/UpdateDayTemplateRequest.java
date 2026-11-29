package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of {@code PUT /api/v1/admin/day-templates/{id}}: the template's new name and description. */
public record UpdateDayTemplateRequest(@NotBlank @Size(max = 150) String name, @Size(max = 1000) String description) {
}
