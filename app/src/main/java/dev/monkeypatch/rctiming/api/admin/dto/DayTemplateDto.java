package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplate;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateBody;

import java.time.Instant;

/**
 * A day template under {@code /api/v1/admin/day-templates} (#871). The list answers the summary fields with
 * {@code body} null; reading one template also carries its whole plan.
 */
public record DayTemplateDto(Long id, String name, String description, int dayCount, int spanCount, int groupCount,
                             Instant createdAt, Instant updatedAt, DayTemplateBody body) {

    /** The summary, without the plan. */
    public static DayTemplateDto summary(DayTemplate t) {
        return of(t, null);
    }

    /** The summary and the whole plan. */
    public static DayTemplateDto detail(DayTemplate t) {
        return of(t, t.getBody());
    }

    private static DayTemplateDto of(DayTemplate t, DayTemplateBody body) {
        int spans = 0;
        int groups = 0;
        for (DayTemplateBody.Day day : t.getBody().days()) {
            spans += day.spans().size();
            for (DayTemplateBody.Span span : day.spans()) {
                groups += span.groups().size();
            }
        }
        return new DayTemplateDto(t.getId(), t.getName(), t.getDescription(), t.getBody().days().size(), spans, groups,
                t.getCreatedAt(), t.getUpdatedAt(), body);
    }
}
