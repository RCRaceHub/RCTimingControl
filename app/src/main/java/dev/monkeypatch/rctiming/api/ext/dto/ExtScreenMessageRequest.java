package dev.monkeypatch.rctiming.api.ext.dto;

import dev.monkeypatch.rctiming.screens.ScreenMessage;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * A full-screen message for the screens listed (#750). {@code style} is {@code hold} or {@code announce}, {@code level}
 * {@code info}, {@code warning} or {@code urgent}; {@code seconds} left out means until cleared. The service checks the
 * values again and answers 400 with the reason.
 */
public record ExtScreenMessageRequest(@NotEmpty @Size(max = 100) List<@NotNull Long> screenIds,
                                      @Size(max = 200) String title, @Size(max = 500) String text,
                                      @Size(max = 20) String style, @Size(max = 20) String level, Integer seconds) {

    /** The message in the form the service takes. */
    public ScreenMessage message() {
        return new ScreenMessage(title, text, style, level, seconds);
    }
}
