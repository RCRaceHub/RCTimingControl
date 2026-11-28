package dev.monkeypatch.rctiming.query.racecontrol;

/**
 * A driver on a race's grid who could still be the owner of an unknown transponder: not withdrawn and not marked
 * did-not-start ({@link TransponderHintQuery#raceCandidates}).
 *
 * @param entryId      the entry
 * @param competitorId the competitor, or null when the entry has none
 * @param driverName   the competitor's display name, or "Unknown"
 * @param carNumber    the entry's car number for this race, or null when none was recorded
 */
public record RaceCandidateDto(long entryId, Long competitorId, String driverName, String carNumber) {}
