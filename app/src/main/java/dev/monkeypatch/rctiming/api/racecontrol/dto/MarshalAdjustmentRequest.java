package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The body of {@code POST /race-control/race/{raceId}/marshal-adjustment}: one lap added to or taken off an entry.
 * {@code lapDelta} must be +1 or -1; anything else is refused with a 400. The transponder number may be left out,
 * and then the entry's primary transponder is recorded.
 */
public record MarshalAdjustmentRequest(
        @NotNull Long entryId,
        String transponderNumber,  // optional: the entry's primary transponder when left out
        @NotNull Integer lapDelta  // +1 or -1
) {
}
