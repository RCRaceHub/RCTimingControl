package dev.monkeypatch.rctiming.persistence;

/**
 * An entity with a numeric database id: null while it is new and unsaved, set by {@link JooqRepository#save} on
 * insert. The base repository reads and sets it through this, so no repository repeats the two accessors.
 */
public interface Identified {

    Long getId();

    void setId(Long id);
}
