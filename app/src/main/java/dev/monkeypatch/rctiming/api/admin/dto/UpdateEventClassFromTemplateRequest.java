package dev.monkeypatch.rctiming.api.admin.dto;

/**
 * The body of {@code POST /api/v1/admin/events/{eventId}/classes/{classId}/update-from-template}: whether the class
 * keeps its format override (true) or has it cleared (false, also when the field is missing).
 */
public record UpdateEventClassFromTemplateRequest(boolean keepOverrides) {}
