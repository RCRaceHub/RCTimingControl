package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/v1/admin/day-templates}: the event whose day plan to save, and the template's name. With
 * {@code replaceExisting} true a template of the same name is overwritten instead of refused with 409.
 */
public record SaveDayTemplateRequest(@NotNull Long eventId, @NotBlank @Size(max = 150) String name,
                                     @Size(max = 1000) String description,
                                     Boolean replaceExisting) {
}
