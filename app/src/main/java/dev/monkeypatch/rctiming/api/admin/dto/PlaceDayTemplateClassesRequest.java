package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotNull;

/** Body of {@code POST /api/v1/admin/day-templates/{id}/place-classes}: the event whose new classes the template groups. */
public record PlaceDayTemplateClassesRequest(@NotNull Long eventId) {
}
