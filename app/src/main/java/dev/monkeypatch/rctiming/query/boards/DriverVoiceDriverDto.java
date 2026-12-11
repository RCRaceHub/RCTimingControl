package dev.monkeypatch.rctiming.query.boards;

import java.util.List;

/**
 * One driver a phone can listen for at a meeting (the driver voice experiment, #1007): a competitor with every one of
 * their entries there, because a driver in two classes has two entries and the cues name the entry.
 *
 * @param competitorId the competitor
 * @param name         the name the public may see
 * @param entryIds     the competitor's entries at the meeting that have not been withdrawn
 */
public record DriverVoiceDriverDto(long competitorId, String name, List<Long> entryIds) {}
