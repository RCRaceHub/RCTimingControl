package dev.monkeypatch.rctiming.experimental;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The features currently in test behind an admin switch (#886). Add an {@link ExperimentalFeature} to {@link #LIVE}
 * when a new feature ships behind a switch, gate it with {@link ExperimentalSettingsService#isOn}, and remove the
 * entry when the feature becomes the normal way (the day planner, #869, did on 2026-11-30). While the list is empty
 * the Experimental menu entry and page are hidden, so a club with nothing in test sees nothing about it.
 */
@Component
public class ExperimentalFeatures {

    /** The features in test now. Empty when nothing is. */
    static final List<ExperimentalFeature> LIVE = List.of();

    private final List<ExperimentalFeature> features;

    public ExperimentalFeatures() {
        this(LIVE);
    }

    ExperimentalFeatures(List<ExperimentalFeature> features) {
        this.features = List.copyOf(features);
    }

    /** Every feature in test, in the order the page shows them. */
    public List<ExperimentalFeature> all() {
        return features;
    }

    /** Whether {@code key} names a feature in test. */
    public boolean knows(String key) {
        return features.stream().anyMatch(f -> f.key().equals(key));
    }
}
