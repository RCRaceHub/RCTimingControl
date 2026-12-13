package dev.monkeypatch.rctiming.timing.dto;

/**
 * A transponder number linked to an entry in a race (#1034), for race control's "Linked this race" list.
 *
 * @param transponderNumber the number
 * @param entryId           the entry it is linked to
 * @param driverName        the driver's name as live timing shows it, or null if not loaded
 * @param carNumber         the car number in this race, or null if none
 * @param laps              laps the entry has completed
 */
public record LinkedTransponderDto(String transponderNumber, long entryId, String driverName, String carNumber,
                                   int laps) {}
