package dev.monkeypatch.rctiming.api.boards.dto;

/**
 * Whether spoken driver cues are being sent for a race (#1007): the experiment is on and the race director has not
 * turned it off for the race.
 *
 * @param enabled true when cues are being sent
 */
public record DriverVoiceStatusDto(boolean enabled) {}
