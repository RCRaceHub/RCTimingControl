package dev.monkeypatch.rctiming.domain.competitor;

/**
 * Where a number first reached a competitor's transponder list (#1177). Stored by name in
 * {@code competitor_transponders.source}, which a CHECK constraint limits to these values.
 */
public enum CompetitorTransponderSource {
    /** The number was on one of the competitor's event entries (the backfill, a walk-in or a swap on the day). */
    ENTRY,
    /** An entry import (RaceHub or CSV) carried the number. */
    IMPORT,
    /** Race control linked an unknown number to the competitor's entry during a race. */
    LINK,
    /** The number was named as the competitor's in open practice. */
    PRACTICE,
    /** An official added the number on the competitor by hand. */
    MANUAL
}
