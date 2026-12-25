package dev.monkeypatch.rctiming.api.scrutineering.dto;

import dev.monkeypatch.rctiming.api.scrutineering.dto.ScrutineerBoardDto.DriverDto;
import dev.monkeypatch.rctiming.domain.scrutineering.ScrutineeringBoardService.PostRaceRace;
import java.util.List;

/**
 * One finished race for the scrutineer screen's post-race tab.
 *
 * @param raceId  the race
 * @param label   such as "4WD Heat 2"
 * @param drivers the drivers with post-race items; each item's state is its latest post-race result for this race
 */
public record PostRaceRaceDto(long raceId, String label, List<DriverDto> drivers) {

    /** The race as the API shows it. */
    public static PostRaceRaceDto from(PostRaceRace r) {
        return new PostRaceRaceDto(r.raceId(), r.label(), r.drivers().stream().map(DriverDto::from).toList());
    }
}
