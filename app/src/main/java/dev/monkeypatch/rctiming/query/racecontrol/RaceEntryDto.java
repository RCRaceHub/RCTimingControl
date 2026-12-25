package dev.monkeypatch.rctiming.query.racecontrol;

import java.util.List;

/**
 * One driver on a race's grid ({@link RaceEntriesQuery}).
 *
 * @param racerName the competitor's display name, or "Unknown" when the competitor row is missing
 * @param carNumber the entry's car number for this race, or null when none was recorded
 * @param gridPosition the place on the grid (1 to N), or null when the race has no grid places
 * @param locked an official locked this driver's place in the heat organiser (#1119)
 * @param previousLabel the round of the driver's latest earlier result in the same class, such as "Q1", or null when
 *                      the driver has no earlier result (#1118)
 * @param previousPosition the driver's place in that result, or null
 * @param previousBestLapMs the driver's best lap in that result in milliseconds, or null
 * @param transponders the entry's primary and, if it has one, secondary transponder number, so the heat organiser
 *                     can warn when two drivers of a heat share a number (#1120)
 */
public record RaceEntryDto(long entryId, String racerName, String carNumber, Integer gridPosition, boolean locked,
                           String previousLabel, Integer previousPosition, Long previousBestLapMs,
                           List<String> transponders) {}
