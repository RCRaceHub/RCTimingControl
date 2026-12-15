package dev.monkeypatch.rctiming.timing;

/**
 * The race clock of a timed race has reached zero (#1066): cars are still finishing their lap, and the race itself
 * ends later. Published by {@code AnnouncerCueService}'s one end-of-time timer for every timed race, whatever the
 * club's finish horn and countdown settings say, so a listener (the planned OBS module) never depends on them.
 * Runs on the announcer's scheduler thread, outside any transaction, and is not published for a race that has
 * stopped, finished or been restarted since the timer was set.
 *
 * @param raceId the race
 */
public record RaceTimeUpEvent(long raceId) {}
