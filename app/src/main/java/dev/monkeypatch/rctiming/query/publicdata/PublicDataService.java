package dev.monkeypatch.rctiming.query.publicdata;

import dev.monkeypatch.rctiming.config.PublicApiProperties;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.competitor.PublicNames;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.query.boards.BoardQuery;
import dev.monkeypatch.rctiming.query.boards.BoardRaceDto;
import dev.monkeypatch.rctiming.query.boards.EventBoardService;
import dev.monkeypatch.rctiming.query.boards.QualifyingBoardDto;
import dev.monkeypatch.rctiming.query.boards.RaceBoardService;
import dev.monkeypatch.rctiming.query.championship.ChampionshipInfoDto;
import dev.monkeypatch.rctiming.query.championship.ChampionshipInfoQuery;
import dev.monkeypatch.rctiming.query.championship.ChampionshipStandingsQuery;
import dev.monkeypatch.rctiming.query.championship.StandingsRowDto;
import dev.monkeypatch.rctiming.query.event.EventScheduleQuery;
import dev.monkeypatch.rctiming.query.racecontrol.ResultSnapshotQuery;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The read surface for people outside the club's own screens (#1051): events, their races, results with lap history,
 * live timing, qualifying and championship standings. One place for the two rules every public read must follow, so
 * the spectator pages and the public data API cannot disagree:
 *
 * <ul>
 *   <li><b>Names go through {@link PublicNames}</b> (#265), so a driver whose name is restricted is shown as the
 *       official set it, never in full.</li>
 *   <li><b>A draft meeting does not exist</b> for the public data API: its races, results and tables answer 404
 *       (see {@link EventScheduleQuery#publicEvent}). The older spectator endpoints keep their own rules.</li>
 * </ul>
 *
 * <p>Called by {@code PublicDataController} (and, for results and standings, the older public controllers) on a
 * request thread. No transaction of its own: each query it calls reads its own snapshot, and live timing comes from
 * the timing thread's in-memory state. Nothing here writes.
 */
@Service
public class PublicDataService {

    private final EventScheduleQuery events;
    private final BoardQuery boardQuery;
    private final EventBoardService eventBoards;
    private final RaceBoardService raceBoards;
    private final ResultSnapshotQuery results;
    private final ChampionshipStandingsQuery standings;
    private final ChampionshipInfoQuery championshipInfo;
    private final PublicNames publicNames;
    private final PublicRaceEntriesQuery raceEntries;
    private final PublicApiProperties properties;

    public PublicDataService(EventScheduleQuery events, BoardQuery boardQuery, EventBoardService eventBoards,
                             RaceBoardService raceBoards, ResultSnapshotQuery results,
                             ChampionshipStandingsQuery standings, ChampionshipInfoQuery championshipInfo,
                             PublicNames publicNames, PublicRaceEntriesQuery raceEntries,
                             PublicApiProperties properties) {
        this.events = events;
        this.boardQuery = boardQuery;
        this.eventBoards = eventBoards;
        this.raceBoards = raceBoards;
        this.results = results;
        this.standings = standings;
        this.championshipInfo = championshipInfo;
        this.publicNames = publicNames;
        this.raceEntries = raceEntries;
        this.properties = properties;
    }

    /** Every meeting that is not a draft, newest first. */
    public List<EventScheduleQuery.PublicEvent> events() {
        return events.publicEvents();
    }

    /**
     * @throws EntityNotFoundException (404) if there is no such meeting or it is a draft
     */
    public EventScheduleQuery.PublicEvent event(long eventId) {
        return events.publicEvent(eventId)
                .orElseThrow(() -> new EntityNotFoundException("Event not found: " + eventId));
    }

    /**
     * Every race of a meeting in run order, whatever its status.
     *
     * @throws EntityNotFoundException (404) if there is no such meeting or it is a draft
     */
    public List<BoardRaceDto> races(long eventId) {
        event(eventId);
        return boardQuery.racesOfEvent(eventId);
    }

    /**
     * Who is in each race of a meeting that has not finished, in run order, with public names.
     *
     * <p>Transponder numbers are the sensitive part. For {@code tokenCaller} (the {@code READ} scope, made on purpose
     * by an admin) every entry carries its numbers. For an anonymous caller they are left out unless the club switched
     * on {@code rctiming.public-api.anonymous-transponders}, and even then an entry whose competitor's name is
     * restricted ({@code INITIALS} or {@code HIDE}) has none, since a number would identify the driver the name
     * is hiding, and a number a restricted entry holds is also left off any other entry. Withdrawn entries are never listed.
     *
     * @param tokenCaller true when called through {@code /api/ext/v1}, false for the anonymous public address
     * @param limit       the most races to list, counted from the next to run, or null for every unfinished race
     * @throws EntityNotFoundException (404) if there is no such meeting or it is a draft
     * @throws IllegalArgumentException (400) if {@code limit} is below 1
     */
    public PublicRaceEntriesDto entries(long eventId, boolean tokenCaller, Integer limit) {
        event(eventId);
        if (limit != null && limit < 1) {
            throw new IllegalArgumentException("limit must be 1 or more");
        }
        PublicNames.Snapshot names = publicNames.snapshot();
        List<PublicRaceEntriesQuery.RaceRows> races = raceEntries.forEvent(eventId);
        // A number can sit on several entries (one driver in two classes, or a shared transponder), so a number on
        // a restricted driver's entry is held back from every entry on the anonymous address
        Set<String> restrictedNumbers = new HashSet<>();
        races.forEach(race -> race.rows().stream().filter(row -> isRestricted(names, row))
                .forEach(row -> restrictedNumbers.addAll(row.transponders())));
        boolean withNumbers = tokenCaller || properties.anonymousTransponders();
        List<PublicRaceEntriesQuery.RaceRows> shown = limit == null ? races
                : races.subList(0, Math.min(limit, races.size()));
        return new PublicRaceEntriesDto(shown.stream()
                .map(race -> new PublicRaceEntriesDto.RaceEntries(race.raceId(), race.entriesFinal(),
                        race.rows().stream()
                                .map(row -> toEntry(row, names, withNumbers, tokenCaller, restrictedNumbers))
                                .toList()))
                .toList());
    }

    private static boolean isRestricted(PublicNames.Snapshot names, PublicRaceEntriesQuery.Row row) {
        return row.competitorId() != null && names.restricted().containsKey(row.competitorId());
    }

    private static PublicRaceEntriesDto.Entry toEntry(PublicRaceEntriesQuery.Row row, PublicNames.Snapshot names,
                                                      boolean withNumbers, boolean tokenCaller,
                                                      Set<String> restrictedNumbers) {
        List<String> numbers = null;
        if (withNumbers) {
            numbers = tokenCaller ? row.transponders()
                    : isRestricted(names, row) ? null
                    : row.transponders().stream().filter(n -> !restrictedNumbers.contains(n)).toList();
        }
        return new PublicRaceEntriesDto.Entry(row.entryId(), names.of(row.competitorId(), row.driverName(),
                row.carNumber()), row.carNumber(), numbers, row.gridSlot());
    }

    /**
     * One race.
     *
     * @throws EntityNotFoundException (404) if there is no such race or its meeting is a draft
     */
    public BoardRaceDto race(long raceId) {
        requireVisible(raceId);
        return boardQuery.race(raceId).orElseThrow(() -> new EntityNotFoundException("Race not found: " + raceId));
    }

    /**
     * The overall qualifying order of each class of a meeting.
     *
     * @throws EntityNotFoundException (404) if there is no such meeting or it is a draft
     */
    public QualifyingBoardDto qualifying(long eventId) {
        event(eventId);
        return eventBoards.qualifying(eventId);
    }

    /**
     * The stored result of a finished race, with its lap history, for a race of a visible meeting.
     *
     * @throws EntityNotFoundException (404) if the race is unknown, its meeting is a draft, or it has no result yet
     */
    public ResultSnapshotDto results(long raceId) {
        requireVisible(raceId);
        return namedResults(raceId);
    }

    /**
     * The stored result of a finished race as the older spectator endpoint serves it, with no check on the meeting.
     *
     * @throws EntityNotFoundException (404) if the race has no stored result
     */
    public ResultSnapshotDto namedResults(long raceId) {
        ResultSnapshotDto snapshot = results.load(raceId);
        return new ResultSnapshotDto(snapshot.raceId(), snapshot.raceLabel(), snapshot.finishedAt(),
                publicNames.rows(snapshot.positions()), snapshot.lapHistory(), snapshot.clubBranding());
    }

    /**
     * The live table of a race on track: one row per car with position, laps and times; empty when the race has no
     * live timing.
     *
     * @throws EntityNotFoundException (404) if the race is unknown or its meeting is a draft
     */
    public List<LiveTimingRowDto> liveTiming(long raceId) {
        requireVisible(raceId);
        return raceBoards.liveTiming(raceId);
    }

    /**
     * A championship's standings worked out on demand from the result snapshots, ranked, with public names.
     *
     * @throws EntityNotFoundException (404) if the championship does not exist
     */
    public List<StandingsRowDto> standings(long championshipId) {
        PublicNames.Snapshot names = publicNames.snapshot();
        return standings.computeStandings(championshipId).stream()
                .map(r -> new StandingsRowDto(r.driverId(), names.of(r.driverId(), r.displayName(), null),
                        r.racingClassId(), r.totalPoints(), r.position(), r.rounds(), r.category()))
                .toList();
    }

    /**
     * A championship's name and the classes it scores.
     *
     * @throws EntityNotFoundException (404) if the championship does not exist
     */
    public ChampionshipInfoDto championship(long championshipId) {
        return championshipInfo.find(championshipId);
    }

    private void requireVisible(long raceId) {
        events.publicEventOfRace(raceId)
                .orElseThrow(() -> new EntityNotFoundException("Race not found: " + raceId));
    }
}
