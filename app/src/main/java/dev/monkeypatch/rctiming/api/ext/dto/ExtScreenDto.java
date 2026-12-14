package dev.monkeypatch.rctiming.api.ext.dto;

import dev.monkeypatch.rctiming.screens.Screen;

/** A display screen a tool may send a message to (#750): its id for the requests below, and its name. */
public record ExtScreenDto(long id, String name) {

    public static ExtScreenDto from(Screen screen) {
        return new ExtScreenDto(screen.getId(), screen.getName());
    }
}
