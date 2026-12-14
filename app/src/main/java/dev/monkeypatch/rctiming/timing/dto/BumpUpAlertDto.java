package dev.monkeypatch.rctiming.timing.dto;

import java.util.List;

/**
 * The frame on {@code /topic/race/{finishedRaceId}/bump-up-alert}: entries promoted when a lower final finishes.
 *
 * @param finishedRaceId  the final that finished
 * @param promotedEntryIds ids of the entries bumped up
 */
public record BumpUpAlertDto(long finishedRaceId, List<Long> promotedEntryIds) {
}
