package dev.monkeypatch.rctiming.experimental;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Which experimental features are switched on (#886). Each is off until an admin turns it on, so a saved document
 * that lacks a field, or none at all, means off. Stored as JSON so the next experimental feature adds a field here
 * and needs no migration. Unknown properties are ignored, so a document saved by a later version still reads.
 *
 * @param dayPlanner the day planner (#869): the Planner page and its API
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExperimentalSettings(boolean dayPlanner) {

    /** Everything off, as on a club that has never opened the switch. */
    public static ExperimentalSettings defaults() {
        return new ExperimentalSettings(false);
    }
}
