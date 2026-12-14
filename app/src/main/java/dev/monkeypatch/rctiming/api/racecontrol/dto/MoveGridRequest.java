package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * The body of {@code POST /race-control/race/{raceId}/move-grid}: put {@code entryId} at grid place
 * {@code targetPosition} (counted from 1) in the heat in the path.
 *
 * @param allRounds also make the same move in every other practice and qualifying round where the same heat is
 *                  still pending
 */
public record MoveGridRequest(
        @NotNull Long entryId,
        @NotNull @Min(1) Integer targetPosition,
        boolean allRounds
) {
}
