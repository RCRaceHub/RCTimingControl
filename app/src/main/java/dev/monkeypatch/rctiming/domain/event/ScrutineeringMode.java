package dev.monkeypatch.rctiming.domain.event;

/**
 * How an event uses scrutineering ({@link Event#getScrutineeringMode()}), set per event by race control. It only
 * takes effect while the {@code scrutineering} experiment switch is on; with it off, every event behaves as OFF.
 */
public enum ScrutineeringMode {
    OFF("Off"),
    RECORD("Record checks only"),
    HOLD("Hold the start for scrutineering");

    private final String label;

    ScrutineeringMode(String label) {
        this.label = label;
    }

    /** What an official reads, such as "Record checks only". */
    public String label() {
        return label;
    }

    /** True when checks are collected for the event, so the scrutineer screen and the boards' mark are shown. */
    public boolean collects() {
        return this != OFF;
    }

    /** True when an unchecked driver holds the start of a heat. */
    public boolean holds() {
        return this == HOLD;
    }
}
