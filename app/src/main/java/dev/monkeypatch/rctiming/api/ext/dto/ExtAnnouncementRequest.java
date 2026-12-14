package dev.monkeypatch.rctiming.api.ext.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Something for the announcer to say (#750): the race whose announcer says it, and the words (at most 200 characters). */
public record ExtAnnouncementRequest(@NotNull Long raceId, @NotBlank @Size(max = 200) String text) {
}
