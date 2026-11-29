package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.experimental.ExperimentalSettings;

/** The experimental feature switches, as sent to and from the browser (#886). */
public record ExperimentalSettingsDto(boolean dayPlanner) {

    public static ExperimentalSettingsDto from(ExperimentalSettings settings) {
        return new ExperimentalSettingsDto(settings.dayPlanner());
    }

    public ExperimentalSettings toSettings() {
        return new ExperimentalSettings(dayPlanner);
    }
}
