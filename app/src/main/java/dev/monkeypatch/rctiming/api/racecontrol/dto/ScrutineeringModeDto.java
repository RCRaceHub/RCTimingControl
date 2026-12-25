package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.domain.event.ScrutineeringMode;
import jakarta.validation.constraints.NotNull;

/**
 * The body of the update and the answer of both calls.
 *
 * @param mode {@code OFF}, {@code RECORD} or {@code HOLD}
 */
public record ScrutineeringModeDto(@NotNull ScrutineeringMode mode) {
}
