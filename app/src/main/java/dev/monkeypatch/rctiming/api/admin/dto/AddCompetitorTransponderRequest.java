package dev.monkeypatch.rctiming.api.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The body of {@code POST /{id}/transponders}: a number to add to the competitor's list, with an optional label. */
public record AddCompetitorTransponderRequest(@NotBlank @Size(max = 50) String transponderNumber,
                                              @Size(max = 100) String label) {}
