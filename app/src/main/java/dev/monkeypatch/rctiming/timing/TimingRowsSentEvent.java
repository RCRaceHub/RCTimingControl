package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;

import java.util.List;

/**
 * A race's table of live timing rows was sent to the boards: published by {@link LapTimingService} from the one place
 * every send goes through, on the timing thread or a request thread, with the race's send lock held. It lets a feature
 * that reacts to each table (the driver voice cues, #1007) listen without the timing service knowing about it.
 * Listeners run on the publishing thread, so they must be quick and must not throw.
 *
 * @param raceId the race
 * @param rows   the table as sent, best placed first, with derived values
 */
public record TimingRowsSentEvent(long raceId, List<LiveTimingRowDto> rows) {}
