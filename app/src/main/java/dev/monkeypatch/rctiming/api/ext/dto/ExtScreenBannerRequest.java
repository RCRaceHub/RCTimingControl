package dev.monkeypatch.rctiming.api.ext.dto;

import dev.monkeypatch.rctiming.screens.ScreenBanner;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** A strip along the bottom of the screens listed (#750). {@code seconds} left out means until cleared. */
public record ExtScreenBannerRequest(@NotEmpty @Size(max = 100) List<@NotNull Long> screenIds,
                                     @Size(max = 500) String text, @Size(max = 20) String level, Integer seconds) {

    /** The banner in the form the service takes. */
    public ScreenBanner banner() {
        return new ScreenBanner(text, level, seconds);
    }
}
