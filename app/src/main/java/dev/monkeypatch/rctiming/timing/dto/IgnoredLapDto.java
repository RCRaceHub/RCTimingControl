package dev.monkeypatch.rctiming.timing.dto;

/**
 * A crossing left out because it came sooner than the car's minimum lap (#1193), sent to officials on
 * {@code /topic/race/{raceId}/ignored-lap} and {@code /topic/practice/{sessionId}/ignored-lap} so it can be flashed up.
 *
 * @param driverName the car's name on that screen; null for a car practice does not know
 * @param carNumber  the car's number in the race; null in practice, where cars have none
 * @param sinceMs    milliseconds since the car's last counted crossing
 * @param minimumMs  the minimum lap in milliseconds
 * @param atMs       when the server handled the crossing, epoch milliseconds
 */
public record IgnoredLapDto(String transponderNumber, String driverName, String carNumber, long sinceMs,
                            long minimumMs, long atMs) {
}
