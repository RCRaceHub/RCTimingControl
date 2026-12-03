package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * The body of {@code POST /race-control/race/{raceId}/lap-split}: split lap {@code lapNumber} (its number in the
 * timed result) of an entry so that the first new lap lasts {@code firstPartMs}. {@code unlockEarlierRound} is an
 * admin's acknowledgement that a later round has started, so the round is locked and later grids will not change.
 */
public record LapSplitRequest(
        @NotNull Long entryId,
        @NotNull @Positive Integer lapNumber,
        @NotNull @Positive Long firstPartMs,
        @Size(max = 500) String reason,
        boolean unlockEarlierRound
) {
}
