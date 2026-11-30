package dev.monkeypatch.rctiming.experimental;

/**
 * A feature that ships behind an admin switch while it is being tried out (#886).
 *
 * @param key         the stable name the saved switch and the code that gates on it use
 * @param label       the name shown on the Experimental page
 * @param description what switching it on does, in a sentence or two for the admin
 */
public record ExperimentalFeature(String key, String label, String description) {}
