package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateService.Placed;

/** What placing new classes did: how many joined a group and how many still need one. */
public record PlacedDayTemplateClassesDto(int placed, int unplaced) {

    public static PlacedDayTemplateClassesDto from(Placed placed) {
        return new PlacedDayTemplateClassesDto(placed.placed(), placed.unplaced());
    }
}
