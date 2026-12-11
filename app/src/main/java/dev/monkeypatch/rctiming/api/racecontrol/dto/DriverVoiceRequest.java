package dev.monkeypatch.rctiming.api.racecontrol.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The race director's choice for one race's driver voice (#1007).
 *
 * @param enabled true to send spoken cues for the race, false to stop them; required, so a body without it is a 400
 *                and not a silent "off"
 */
public record DriverVoiceRequest(@NotNull Boolean enabled) {}
