package dev.monkeypatch.rctiming.timing.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Request body (#1034) for POST /api/v1/race-control/race/{raceId}/transponders/swap: two entries in the race
 * whose cars carried each other's transponders.
 */
public record SwapDriversRequestDto(
        @NotNull Long entryIdA,
        @NotNull Long entryIdB
) {}
