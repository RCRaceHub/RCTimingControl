package dev.monkeypatch.rctiming.timing.dto;

/**
 * The frame on {@code /topic/race/{raceId}/unknown-transponder}: a transponder that matched no entry, or more than one,
 * in the running race.
 *
 * @param raceId            the race
 * @param transponderNumber the number seen
 * @param passings          how many crossings of the number the race has seen
 * @param seenAtMs          server time of this crossing, in epoch milliseconds
 */
public record UnknownTransponderDto(long raceId, String transponderNumber, int passings, long seenAtMs) {
}
