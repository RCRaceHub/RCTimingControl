package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringBoardService.BoardDriver;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringBoardService.BoardRace;

import java.util.List;

/**
 * One open race for the scrutineer screen.
 *
 * @param raceId  the race
 * @param roundId the race's round, which random picks belong to
 * @param label   such as "4WD Heat 2"
 * @param status  the race's status
 * @param held    true while the start is held for scrutineering
 * @param drivers the drivers on the grid
 */
public record ScrutineerBoardDto(long raceId, long roundId, String label, String status, boolean held,
                                 List<DriverDto> drivers) {

    /**
     * One driver and where each checklist item stands.
     *
     * @param cleared true when every item needed for this race has a pass that counts
     * @param failed  true when an item's latest check is a fail
     */
    public record DriverDto(long entryId, String name, String carNumber, Integer gridPosition,
                            List<String> transponders, boolean cleared, boolean failed, List<ItemStatusDto> items) {

        /** The driver as the API shows it. */
        public static DriverDto from(BoardDriver d) {
            return new DriverDto(d.entryId(), d.name(), d.carNumber(), d.gridPosition(), d.transponders(),
                    d.cleared(), d.failed(), d.items().stream().map(ItemStatusDto::from).toList());
        }
    }

    /** The race as the API shows it. */
    public static ScrutineerBoardDto from(BoardRace r) {
        return new ScrutineerBoardDto(r.raceId(), r.roundId(), r.label(), r.status(), r.held(),
                r.drivers().stream().map(DriverDto::from).toList());
    }
}
