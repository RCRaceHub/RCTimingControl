package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The body of {@code POST /race-control/race/{raceId}/move-later}: the pending race in the path should run straight
 * after {@code afterRaceId}, a later pending race of the same event. With {@code restartFirst} a race that has been
 * called or started is restarted from scratch in the same step, once the move is known to be allowed.
 */
public record MoveHeatLaterRequest(@NotNull Long afterRaceId, boolean restartFirst) {
}
