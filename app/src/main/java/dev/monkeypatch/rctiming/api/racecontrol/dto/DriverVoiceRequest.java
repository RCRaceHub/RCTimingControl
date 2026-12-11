package dev.monkeypatch.rctiming.api.racecontrol.dto;

/**
 * The race director's choice for one race's driver voice (#1007).
 *
 * @param enabled true to send spoken cues for the race, false to stop them
 */
public record DriverVoiceRequest(boolean enabled) {}
