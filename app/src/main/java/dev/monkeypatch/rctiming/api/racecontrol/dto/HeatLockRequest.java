package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The body of {@code POST /race-control/race/{raceId}/lock}: lock or unlock the heat, or one driver in it.
 *
 * @param entryId the driver to lock or unlock, or null for the whole heat
 * @param locked  true to lock, false to unlock
 */
public record HeatLockRequest(Long entryId, @NotNull Boolean locked) {
}
