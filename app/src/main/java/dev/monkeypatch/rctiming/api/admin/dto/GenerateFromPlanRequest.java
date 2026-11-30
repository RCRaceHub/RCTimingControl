package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * The body of {@code POST /api/v1/admin/events/{id}/day-plan/generate} and {@code .../regenerate}: how big the
 * heats are. {@code maxCarsPerHeat} is optional: when null each class uses the most cars per heat set on its format
 * (#869). {@code minCarsPerHeat} is optional and takes the default when null. {@code heatLineups} is optional: the
 * heats an official arranged by hand on the review screen, for the groups they name; the other groups are dealt.
 */
public record GenerateFromPlanRequest(
        @Min(1) @Max(64) Integer maxCarsPerHeat,
        @Min(1) @Max(64) Integer minCarsPerHeat,
        @Size(max = 200) List<@Valid @NotNull HeatLineup> heatLineups
) {

    /**
     * One group's arranged heats: the entry ids of each heat in car order, for the group of the span whose heats are
     * recorded against the event class.
     */
    public record HeatLineup(@NotNull Long spanId, @NotNull Long eventClassId, @NotNull @Size(max = 64) List<@NotNull @Size(max = 200) List<@NotNull Long>> heats) {}
}
