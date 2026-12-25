package dev.monkeypatch.rctiming.domain.competitor;

/**
 * Where a number first reached a competitor's transponder list (#1177). Stored by name in
 * {@code competitor_transponders.source}, which a CHECK constraint limits to these values.
 */
public enum CompetitorTransponderSource {
    /** The number was on one of the competitor's event entries: the backfill, a walk-in, a swap or a race control link. */
    ENTRY,
    /** An entry import (RaceHub or CSV) carried the number. */
    IMPORT,
    /** The number was named as the competitor's in open practice. */
    PRACTICE,
    /** An official added the number on the competitor by hand. */
    MANUAL
}
