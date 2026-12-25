package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringResult;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * One check to record.
 *
 * @param itemId   the checklist item
 * @param raceId   the race whose window the check is for
 * @param result   {@code PASS} or {@code FAIL}
 * @param postRace true for a check made after the race
 * @param note     an optional note, up to 500 characters
 */
public record RecordCheckRequest(@NotNull Long itemId, @NotNull Long raceId, @NotNull ScrutineeringResult result,
                                 boolean postRace, @Size(max = 500) String note) {
}
