package dev.monkeypatch.rctiming.api.scrutineering.dto;

import jakarta.validation.constraints.NotNull;

/**
 * A driver to add to a random item's picks.
 *
 * @param entryId the entry to pick
 */
public record AddPickRequest(@NotNull Long entryId) {
}
