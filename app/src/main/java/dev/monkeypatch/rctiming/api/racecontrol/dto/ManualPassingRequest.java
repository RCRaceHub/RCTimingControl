package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;

/** The body of {@code POST /race-control/race/{raceId}/manual-passing}: the car whose lap is counted by hand. */
public record ManualPassingRequest(@NotNull Long entryId) {
}
