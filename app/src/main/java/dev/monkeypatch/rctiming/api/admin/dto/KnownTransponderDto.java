package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.competitor.CompetitorTransponder;

import java.time.Instant;

/**
 * One number in a competitor's transponder list (#1177). {@code source} is {@code ENTRY}, {@code IMPORT},
 * {@code LINK}, {@code PRACTICE} or {@code MANUAL}; {@code active} false means the driver no longer uses it.
 * Times are UTC.
 */
public record KnownTransponderDto(String transponderNumber, String label, String source, boolean active,
                                       Instant firstSeenAt, Instant lastSeenAt) {

    public static KnownTransponderDto from(CompetitorTransponder t) {
        return new KnownTransponderDto(t.transponderNumber(), t.label(), t.source().name(), t.active(),
                t.firstSeenAt(), t.lastSeenAt());
    }
}
