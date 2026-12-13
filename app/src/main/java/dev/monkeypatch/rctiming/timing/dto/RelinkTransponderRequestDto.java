package dev.monkeypatch.rctiming.timing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body (#1034) for POST /api/v1/race-control/race/{raceId}/transponders/relink: a number linked in this
 * race and the entry to move it to, or no entry to unlink it and make it unknown again.
 */
public record RelinkTransponderRequestDto(
        @NotBlank @Size(max = 50) String transponderNumber,
        Long entryId
) {}
