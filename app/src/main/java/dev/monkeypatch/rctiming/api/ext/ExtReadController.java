package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.api.pub.dto.PublicEventDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.query.boards.BoardRaceDto;
import dev.monkeypatch.rctiming.query.boards.QualifyingBoardDto;
import dev.monkeypatch.rctiming.query.championship.ChampionshipInfoDto;
import dev.monkeypatch.rctiming.query.championship.StandingsRowDto;
import dev.monkeypatch.rctiming.query.publicdata.PublicDataService;
import dev.monkeypatch.rctiming.query.publicdata.PublicRaceEntriesDto;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The {@code READ} scope of the outside-tool API (#750): the same data and the same rules as the public data API
 * ({@link dev.monkeypatch.rctiming.api.pub.PublicDataController}), for a caller that holds an API token with the
 * {@code READ} scope. Under {@code /api/ext/v1}, so a tool gets one base address and one kind of credential, and
 * the public API can change its access rules without breaking it. {@code SecurityConfig} requires the {@code READ}
 * authority; the switch ({@code rctiming.public-api.enabled}) answers 404 while off. Nothing here writes, a draft
 * meeting does not exist to it, and names are the public form (#265). All work is in {@link PublicDataService}.
 */
@RestController
@RequestMapping("/api/ext/v1")
public class ExtReadController {

    private final PublicDataService data;

    public ExtReadController(PublicDataService data) {
        this.data = data;
    }

    /** Every meeting that is not a draft, newest first, each with the championship it counts towards, if any. */
    @GetMapping("/events")
    public List<PublicEventDto> events() {
        return data.events().stream().map(PublicEventDto::from).toList();
    }

    /** One meeting. 404 if there is no such meeting or it is still a draft. */
    @GetMapping("/events/{eventId}")
    public PublicEventDto event(@PathVariable long eventId) {
        return PublicEventDto.from(data.event(eventId));
    }

    /** Every race of a meeting in run order, whatever its status. 404 if there is no such meeting or it is a draft. */
    @GetMapping("/events/{eventId}/races")
    public List<BoardRaceDto> races(@PathVariable long eventId) {
        return data.races(eventId);
    }

    /**
     * Who is in each race still to run, in run order, finished races left out, for one call over the whole meeting,
     * with every transponder number on each entry (a {@code READ} token is made on purpose by an admin). 404 if there
     * is no such meeting or it is a draft.
     * The optional {@code limit} lists only that many races, from the next to run, to keep the answer small for a
     * small client; 400 if it is below 1.
     */
    @GetMapping("/events/{eventId}/entries")
    public PublicRaceEntriesDto entries(@PathVariable long eventId, @RequestParam(required = false) Integer limit) {
        return data.entries(eventId, true, limit);
    }

    /** The overall qualifying order of each class of a meeting. 404 if there is no such meeting or it is a draft. */
    @GetMapping("/events/{eventId}/qualifying")
    public QualifyingBoardDto qualifying(@PathVariable long eventId) {
        return data.qualifying(eventId);
    }

    /** One race with its status. 404 if there is no such race or its meeting is a draft. */
    @GetMapping("/races/{raceId}")
    public BoardRaceDto race(@PathVariable long raceId) {
        return data.race(raceId);
    }

    /**
     * The stored result of a finished race: positions, and the lap history (every lap of every car, with its time and
     * the car's place at the end of it). 404 if the race is unknown, its meeting is a draft, or it has no result yet.
     */
    @GetMapping("/races/{raceId}/results")
    public ResultSnapshotDto results(@PathVariable long raceId) {
        return data.results(raceId);
    }

    /**
     * The live table of a race on track, one row per car. Empty (not 404) when the race is not live, which includes
     * a finished one: read its result instead. 404 if the race is unknown or its meeting is a draft.
     */
    @GetMapping("/races/{raceId}/live")
    public List<LiveTimingRowDto> live(@PathVariable long raceId) {
        return data.liveTiming(raceId);
    }

    /** A championship's standings, ranked, worked out from the result snapshots. 404 if it does not exist. */
    @GetMapping("/championships/{championshipId}/standings")
    public List<StandingsRowDto> standings(@PathVariable long championshipId) {
        return data.standings(championshipId);
    }

    /** A championship's name and the classes it scores. 404 if it does not exist. */
    @GetMapping("/championships/{championshipId}")
    public ChampionshipInfoDto championship(@PathVariable long championshipId) {
        return data.championship(championshipId);
    }
}
