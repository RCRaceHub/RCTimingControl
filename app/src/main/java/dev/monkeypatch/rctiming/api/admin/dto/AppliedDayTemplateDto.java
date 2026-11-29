package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateService.Applied;

/**
 * What applying a day template did: how many days the event's plan now has and how many of the template's classes the
 * event does not enter, which were left out. The plan itself is read from the event's day plan.
 */
public record AppliedDayTemplateDto(int dayCount, int skippedClasses) {

    public static AppliedDayTemplateDto from(Applied applied) {
        return new AppliedDayTemplateDto(applied.plan().days().size(), applied.skippedClasses());
    }
}
