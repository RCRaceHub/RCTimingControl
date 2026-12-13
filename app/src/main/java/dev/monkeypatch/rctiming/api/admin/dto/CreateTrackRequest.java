package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The body of {@code POST} and {@code PUT /api/v1/admin/tracks}. {@code trackLength} is optional and the unit is not
 * checked. {@code startLineToLoopSeconds} is optional, 0 to 60 seconds (#1038); null reads as 0 on create and
 * keeps the current value on update.
 */
public record CreateTrackRequest(
        @NotBlank @Size(max = 255) String name,
        String venueNotes,
        Double trackLength,
        @DecimalMin("0") @DecimalMax("60") Double startLineToLoopSeconds) {
}
