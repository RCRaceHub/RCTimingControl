package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.query.racecontrol.RaceCandidateDto;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderHintDto;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderHintDto.Kind;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderHintQuery;
import dev.monkeypatch.rctiming.query.racecontrol.TransponderUseDto;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Suggests who owns an unknown transponder (#836), so a referee linking it has somewhere to start. It works from what
 * RCTC already holds and needs no RaceHub: the number's earlier uses on entries and in practice, and the drivers on
 * this race's grid who have not crossed the line yet. It only suggests; the link itself is
 * {@link TransponderLinkService#link}, which still refuses a driver already being timed.
 *
 * <p>Called from a request thread when the referee opens an unknown number, once per number, never from the timing
 * thread. It reads the live race state without changing it.
 */
@Service
public class TransponderHintService {

    /** The most hints one number gets. */
    static final int MAX_HINTS = 8;
    /**
     * Elimination only suggests drivers when this few are left: with the whole grid still to cross the line "has not
     * been seen yet" says nothing.
     */
    static final int MAX_ELIMINATION = 3;

    private final TransponderHintQuery query;
    private final RaceRepository raceRepository;
    private final LapTimingService lapTimingService;
    private final ClubProfileService clubProfileService;

    public TransponderHintService(TransponderHintQuery query, RaceRepository raceRepository,
                                  LapTimingService lapTimingService, ClubProfileService clubProfileService) {
        this.query = query;
        this.raceRepository = raceRepository;
        this.lapTimingService = lapTimingService;
        this.clubProfileService = clubProfileService;
    }

    /**
     * The hints for an unknown number in a race, best first. A driver who has used the number before and is in this
     * race and not yet being timed comes first, with their entry to link. Other drivers who have used it follow as
     * information, then the drivers still to cross the line when only a few are left and the race is running or stopped.
     *
     * <p>Answers an empty list, with no lookup, when the club has switched hints off ({@code transponderHints} in the
     * live timing settings).
     *
     * @throws EntityNotFoundException if there is no such race (HTTP 404)
     */
    public List<TransponderHintDto> hintsFor(long raceId, String transponderNumber) {
        Race race = raceRepository.findById(raceId)
                .orElseThrow(() -> new EntityNotFoundException("Race not found: " + raceId));
        if (!clubProfileService.liveTimingSettings().transponderHints()) {
            return List.of();
        }
        Set<Long> timed = lapTimingService.peek(raceId).map(LiveRaceState::timedEntryIds).orElse(Set.of());
        List<RaceCandidateDto> unseen = query.raceCandidates(raceId).stream()
                .filter(c -> !timed.contains(c.entryId()))
                .toList();
        Map<Long, RaceCandidateDto> unseenByCompetitor = new HashMap<>();
        for (RaceCandidateDto candidate : unseen) {
            if (candidate.competitorId() != null) {
                unseenByCompetitor.putIfAbsent(candidate.competitorId(), candidate);
            }
        }

        List<TransponderHintDto> linkable = new ArrayList<>();
        List<TransponderHintDto> informational = new ArrayList<>();
        Set<Long> hintedEntries = new HashSet<>();
        for (TransponderUseDto use : newestPerCompetitor(query.usesOf(transponderNumber))) {
            RaceCandidateDto target = unseenByCompetitor.get(use.competitorId());
            TransponderHintDto hint = new TransponderHintDto(
                    use.practice() ? Kind.PRACTICE : Kind.USED_BEFORE,
                    target == null ? null : target.entryId(),
                    use.driverName(),
                    target == null ? null : target.carNumber(),
                    describe(use));
            if (target == null) {
                informational.add(hint);
            } else {
                linkable.add(hint);
                hintedEntries.add(target.entryId());
            }
        }

        List<TransponderHintDto> hints = new ArrayList<>(linkable);
        hints.addAll(informational);
        boolean underway = race.getStatus() == RaceStatus.RUNNING || race.getStatus() == RaceStatus.STOPPED;
        if (underway && unseen.size() <= MAX_ELIMINATION) {
            for (RaceCandidateDto candidate : unseen) {
                if (!hintedEntries.contains(candidate.entryId())) {
                    hints.add(new TransponderHintDto(Kind.NOT_SEEN_YET, candidate.entryId(), candidate.driverName(),
                            candidate.carNumber(), "Has not crossed the line yet in this race"));
                }
            }
        }
        return hints.size() > MAX_HINTS ? List.copyOf(hints.subList(0, MAX_HINTS)) : hints;
    }

    /** One use per competitor, the first (newest) in the list's order; entry uses come before practice ones. */
    private static List<TransponderUseDto> newestPerCompetitor(List<TransponderUseDto> uses) {
        Map<Long, TransponderUseDto> byCompetitor = new LinkedHashMap<>();
        for (TransponderUseDto use : uses) {
            byCompetitor.putIfAbsent(use.competitorId(), use);
        }
        return List.copyOf(byCompetitor.values());
    }

    private static String describe(TransponderUseDto use) {
        if (use.practice()) {
            return "Named on this number in practice: " + use.eventName();
        }
        StringBuilder text = new StringBuilder("Used it before: ");
        if (use.className() != null) {
            text.append(use.className()).append(", ");
        }
        text.append(use.eventName());
        if (use.date() != null) {
            text.append(" (").append(use.date()).append(')');
        }
        return text.toString();
    }
}
