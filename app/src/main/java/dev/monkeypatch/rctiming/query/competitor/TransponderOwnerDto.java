package dev.monkeypatch.rctiming.query.competitor;

import java.time.Instant;

/**
 * A driver whose transponder list holds a number (#1177): who, when they last had it, and where it came from
 * ({@code ENTRY}, {@code IMPORT}, {@code LINK}, {@code PRACTICE} or {@code MANUAL}). {@code lastSeenAt} is UTC.
 */
public record TransponderOwnerDto(Long competitorId, String displayName, Instant lastSeenAt, String source) {
}
