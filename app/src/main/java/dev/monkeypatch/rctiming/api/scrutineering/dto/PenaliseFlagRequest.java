package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.race.PenaltyType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * The penalty an official gives for a failed post-race check.
 *
 * @param penaltyType {@code LAP} (laps taken off) or {@code TIME} (seconds added)
 * @param value       laps or seconds, above zero; a lap penalty must be a whole number
 * @param note        optional note kept with the decision, up to 500 characters
 */
public record PenaliseFlagRequest(@NotNull PenaltyType penaltyType, @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal value,
                                  @Size(max = 500) String note) {
}
