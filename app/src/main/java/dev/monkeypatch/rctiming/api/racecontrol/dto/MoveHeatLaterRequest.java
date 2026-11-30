package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The body of {@code POST /race-control/race/{raceId}/move-later}: the pending race in the path should run straight
 * after {@code afterRaceId}, a later pending race of the same event.
 */
public record MoveHeatLaterRequest(@NotNull Long afterRaceId) {
}
