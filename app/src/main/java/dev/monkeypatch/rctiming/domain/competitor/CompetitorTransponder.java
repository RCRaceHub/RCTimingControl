package dev.monkeypatch.rctiming.domain.competitor;

import java.time.Instant;

/**
 * One transponder number in a competitor's list (#1177): the driver's whole history with the number, not an
 * entry's slot. {@code active} false means the driver no longer uses it; the row stays as history but is not used to
 * name cars. Times are UTC microsecond instants.
 */
public record CompetitorTransponder(Long id, Long competitorId, String transponderNumber, String label,
                                    CompetitorTransponderSource source, boolean active, Instant firstSeenAt,
                                    Instant lastSeenAt) {
}
