package dev.monkeypatch.rctiming.timing.dto;

import java.util.List;

/**
 * The frame on {@code /topic/race/{raceId}/warmup}: every entry of a race on the grid the decoder has seen on the
 * warm-up lap. The whole list each time, not a delta.
 *
 * @param raceId       the race
 * @param seenEntryIds ids of the entries seen
 */
public record WarmUpDto(long raceId, List<Long> seenEntryIds) {
}
