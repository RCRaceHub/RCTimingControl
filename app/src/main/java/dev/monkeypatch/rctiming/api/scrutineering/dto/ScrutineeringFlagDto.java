package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringFlag;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringFlagKind;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringFlagService.FlagView;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringFlagStatus;
import java.time.Instant;

/**
 * A scrutineering flag as officials see it.
 *
 * @param id             the flag
 * @param entryId        the flagged entry
 * @param driver         the driver's name
 * @param raceId         the race a post-race flag is about, null for a recheck
 * @param race           that race's name, or null
 * @param kind           {@code POST_RACE} or {@code RECHECK}
 * @param status         {@code OPEN}, {@code PENALISED} (a penalty was applied), {@code DISMISSED} or {@code CLEARED}
 * @param reason         why it was raised: the failed items, or what the official asked to look at
 * @param raisedAt       when it was raised
 * @param resolvedAt     when it was decided, or null
 * @param resolutionNote the decider's note, or null
 */
public record ScrutineeringFlagDto(long id, long entryId, String driver, Long raceId, String race,
                                   ScrutineeringFlagKind kind, ScrutineeringFlagStatus status, String reason,
                                   Instant raisedAt, Instant resolvedAt, String resolutionNote) {

    /** The flag as the API shows it. */
    public static ScrutineeringFlagDto from(FlagView v) {
        ScrutineeringFlag f = v.flag();
        return new ScrutineeringFlagDto(f.getId(), f.getEntryId(), v.driver(), f.getRaceId(), v.race(), f.getKind(),
                f.getStatus(), f.getReason(), f.getRaisedAt(), f.getResolvedAt(), f.getResolutionNote());
    }
}
