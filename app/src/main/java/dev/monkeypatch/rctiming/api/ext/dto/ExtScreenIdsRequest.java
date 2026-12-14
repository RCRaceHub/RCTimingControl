package dev.monkeypatch.rctiming.api.ext.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The screens a command is for (#750), by the ids {@code GET /api/ext/v1/screens} lists. */
public record ExtScreenIdsRequest(@NotEmpty @Size(max = 100) List<@NotNull Long> screenIds) {
}
