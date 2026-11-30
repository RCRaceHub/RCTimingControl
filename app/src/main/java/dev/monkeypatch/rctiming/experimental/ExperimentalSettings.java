package dev.monkeypatch.rctiming.experimental;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * Which experimental features are switched on (#886), by feature key. Each is off until an admin turns it on, so a
 * saved document that lacks the field, or none at all, means everything off. Stored as JSON so a new experiment needs
 * no migration. Unknown properties are ignored, so a document saved by an earlier version (which held a bare
 * {@code dayPlanner} flag) or a later one still reads.
 *
 * @param enabled feature key to whether it is on; a key that is missing is off
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExperimentalSettings(Map<String, Boolean> enabled) {

    public ExperimentalSettings {
        // A null value in a hand-edited document reads as off rather than failing the whole read
        Map<String, Boolean> kept = new java.util.HashMap<>();
        if (enabled != null) {
            enabled.forEach((key, on) -> kept.put(key, Boolean.TRUE.equals(on)));
        }
        enabled = Map.copyOf(kept);
    }

    /** Everything off, as on a club that has never opened the switch. */
    public static ExperimentalSettings defaults() {
        return new ExperimentalSettings(Map.of());
    }

    /** Whether the feature with this key is switched on. */
    public boolean isOn(String key) {
        return Boolean.TRUE.equals(enabled.get(key));
    }
}
