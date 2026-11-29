package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code POST /api/v1/admin/day-templates/{id}/apply}: the event whose day plan the template replaces. With
 * {@code onlyIfEmpty} true the call is refused with 409 when the event already has a plan.
 */
public record ApplyDayTemplateRequest(@NotNull Long eventId, Boolean onlyIfEmpty) {
}
