package dev.monkeypatch.rctiming.api.racecontrol.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringHoldService.HoldState;

import java.util.List;

/**
 * Whether a race's start is held for scrutineering.
 *
 * @param held        true while Start is refused
 * @param uncheckedEntryIds the entries on the grid not yet cleared, empty when everyone is
 */
public record ScrutineeringHoldDto(boolean held, List<Long> uncheckedEntryIds) {

    /** The state as the API shows it. */
    public static ScrutineeringHoldDto from(HoldState s) {
        return new ScrutineeringHoldDto(s.held(), s.uncheckedEntryIds());
    }
}
