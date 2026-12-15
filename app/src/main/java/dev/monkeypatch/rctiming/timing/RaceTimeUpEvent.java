package dev.monkeypatch.rctiming.timing;

/**
 * The race clock of a timed race has reached zero (#1066): cars are still finishing their lap, and the race itself
 * ends later. Published by {@code AnnouncerCueService}'s one end-of-time timer for every timed race, whatever the
 * club's finish horn and countdown settings say, so a listener (the planned OBS module) never depends on them.
 * Published once per run, on the announcer's scheduler thread, outside any transaction and outside its horn lock;
 * a listener must hand its work off at once. Not published for a race that has stopped, finished or been restarted
 * since the timer was set, for a clock that is already at zero when the timers are set (a resume of a race whose time
 * ran out), or for a race that was already running when the app started, as the announcer keeps no timers across a
 * restart of the app.
 *
 * @param raceId the race
 */
public record RaceTimeUpEvent(long raceId) {}
