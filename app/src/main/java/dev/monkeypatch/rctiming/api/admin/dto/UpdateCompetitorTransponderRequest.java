package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.Size;

/**
 * The body of {@code PUT /{id}/transponders/{number}}: {@code active} marks the number in use or no longer in use,
 * and {@code label} sets the label, or clears it when blank. A field left out (null) is not changed.
 */
public record UpdateCompetitorTransponderRequest(Boolean active, @Size(max = 100) String label) {}
