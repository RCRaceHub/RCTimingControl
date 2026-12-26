package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.domain.transponder.TransponderSlot;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * The body of {@code POST /race-control/events/{eventId}/entries/{entryId}/transponder-swap}. Swap one of an
 * entry's transponders. A blank {@code newTransponderNumber} removes a secondary, third or fourth transponder; the primary can
 * only be replaced.
 *
 * <p>{@code position} (from 1, the primary) names the number to change by its place in the entry's list instead of
 * by {@code slot}, so a fifth or later number can be changed or removed (#1177); {@code slot} is then ignored.
 */
public record TransponderSwapRequest(
        TransponderSlot slot,
        @Min(1) @Max(100) Integer position,
        @Size(max = 20) String newTransponderNumber
) {
    /** Needs a slot or a position. */
    @AssertTrue(message = "slot or position is required")
    public boolean hasSlotOrPosition() {
        return slot != null || position != null;
    }
}
