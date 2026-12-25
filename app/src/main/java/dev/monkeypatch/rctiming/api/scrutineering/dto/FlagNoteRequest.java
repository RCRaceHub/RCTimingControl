package dev.monkeypatch.rctiming.api.scrutineering.dto;

import jakarta.validation.constraints.Size;

/**
 * The words that go with a flag action: why a car is flagged for a recheck, or the decider's note on a flag.
 *
 * @param note optional, up to 500 characters
 */
public record FlagNoteRequest(@Size(max = 500) String note) {
}
