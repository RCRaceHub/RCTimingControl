package dev.monkeypatch.rctiming.api.ext.dto;

import dev.monkeypatch.rctiming.screens.ScreenActionResult;

/** How one screen took a command (#750); {@code error} is set when {@code ok} is false. */
public record ExtScreenResultDto(long id, String name, boolean ok, String error) {

    /** The screen's own reason, but never the address the server tried: that stays on the venue network. */
    private static String safe(String error) {
        return error != null && error.startsWith("Cannot reach") ? "The screen could not be reached" : error;
    }

    public static ExtScreenResultDto from(ScreenActionResult result) {
        return new ExtScreenResultDto(result.id(), result.name(), result.ok(), safe(result.error()));
    }
}
