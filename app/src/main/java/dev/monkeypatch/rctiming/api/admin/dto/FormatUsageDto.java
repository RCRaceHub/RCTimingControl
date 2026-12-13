package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.format.EventClassService;

/**
 * Where a format template is used (#1029): how many events and classes hold a copy of it, and how many of those
 * classes have no races yet, so can still be updated from the template.
 */
public record FormatUsageDto(int events, int classes, int updatableClasses) {
    public static FormatUsageDto from(EventClassService.TemplateUsage usage) {
        return new FormatUsageDto(usage.events(), usage.classes(), usage.updatableClasses());
    }
}
