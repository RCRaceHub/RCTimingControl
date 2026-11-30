package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.experimental.ExperimentalFeature;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettings;

import java.util.List;

/**
 * The features in test and whether each is on, as sent to the browser (#886). Empty when nothing is in test, which is
 * how the menu knows to hide the Experimental entry.
 */
public record ExperimentalSettingsDto(List<Feature> features) {

    /** One feature in test: its key, the words the page shows, and whether it is switched on. */
    public record Feature(String key, String label, String description, boolean enabled) {}

    public static ExperimentalSettingsDto from(List<ExperimentalFeature> features, ExperimentalSettings settings) {
        return new ExperimentalSettingsDto(features.stream()
                .map(f -> new Feature(f.key(), f.label(), f.description(), settings.isOn(f.key()))).toList());
    }
}
