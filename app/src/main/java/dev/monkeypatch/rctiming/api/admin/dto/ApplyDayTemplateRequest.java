package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotNull;

/** Body of {@code POST /api/v1/admin/day-templates/{id}/apply}: the event whose day plan the template replaces. */
public record ApplyDayTemplateRequest(@NotNull Long eventId) {
}
