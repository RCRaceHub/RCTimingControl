package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.domain.round.HeatMoveService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * The body of {@code POST /race-control/heat-layout/apply}: the changes staged in the heat organiser, in order.
 *
 * @param steps the staged changes, at most 200
 */
public record HeatLayoutRequest(@NotEmpty @Size(max = 200) List<@Valid Step> steps) {

    /**
     * One staged change.
     *
     * @param kind           {@code MOVE_HEAT} (needs {@code targetRaceId}) or {@code MOVE_GRID} (needs
     *                       {@code targetPosition})
     * @param raceId         the heat the driver is in when the step is made
     * @param entryId        the driver
     * @param targetRaceId   the heat to move to, for {@code MOVE_HEAT}
     * @param targetPosition the grid place to take, counted from 1, for {@code MOVE_GRID}
     * @param allRounds      also make the change in every other round where it can be made
     */
    public record Step(@NotNull HeatMoveService.Step.Kind kind, @NotNull Long raceId, @NotNull Long entryId,
                       Long targetRaceId, @Min(1) Integer targetPosition, boolean allRounds) {
        HeatMoveService.Step toStep() {
            return new HeatMoveService.Step(kind, raceId, entryId, targetRaceId, targetPosition, allRounds);
        }
    }

    /** The steps as the service takes them. */
    public List<HeatMoveService.Step> toSteps() {
        return steps.stream().map(Step::toStep).toList();
    }
}
