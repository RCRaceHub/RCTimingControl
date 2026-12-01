package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.race.LapSplit;
import dev.monkeypatch.rctiming.domain.race.LapSplitRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRestartedEvent;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshot;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotDto;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotJson;
import dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundStatus;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import dev.monkeypatch.rctiming.resultsexport.FinishedRaceCorrected;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Splits one long lap of a finished heat into two (#956), for a lap where the decoder missed a crossing. A split is
 * a {@link LapSplit} correction record: the timed result is never edited. Saving one publishes
 * {@link FinishedRaceCorrected}, which rebuilds the stored result (laps, positions, championship points) and queues
 * the corrected results for RaceHub when the club sends them, exactly as a marshal lap does after a finish.
 *
 * <p>Corrections are open only for a heat of the round being run: once a later round of the event has started, the
 * earlier rounds are locked, because that round's grids were seeded from them. An admin can unlock one on purpose
 * (see {@link #split}); later grids are not changed by it.
 */
@Service
@Transactional
public class LapSplitService {

    private final Clock clock;
    private final RaceRepository raceRepository;
    private final RoundRepository roundRepository;
    private final LapSplitRepository lapSplitRepository;
    private final ResultSnapshotRepository resultSnapshotRepository;
    private final ResultSnapshotJson snapshotJson;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public LapSplitService(RaceRepository raceRepository, RoundRepository roundRepository,
                           LapSplitRepository lapSplitRepository, ResultSnapshotRepository resultSnapshotRepository,
                           ResultSnapshotJson snapshotJson, UserRepository userRepository,
                           ApplicationEventPublisher eventPublisher) {
        this(raceRepository, roundRepository, lapSplitRepository, resultSnapshotRepository, snapshotJson,
                userRepository, eventPublisher, Clock.systemUTC());
    }

    /** For tests: the clock is injected so time can be fixed. */
    LapSplitService(RaceRepository raceRepository, RoundRepository roundRepository,
                    LapSplitRepository lapSplitRepository, ResultSnapshotRepository resultSnapshotRepository,
                    ResultSnapshotJson snapshotJson, UserRepository userRepository,
                    ApplicationEventPublisher eventPublisher, Clock clock) {
        this.clock = clock;
        this.raceRepository = raceRepository;
        this.roundRepository = roundRepository;
        this.lapSplitRepository = lapSplitRepository;
        this.resultSnapshotRepository = resultSnapshotRepository;
        this.snapshotJson = snapshotJson;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Whether the heat's round is locked: a later round of its event has already started. Read by the lap review
     * screen to say why a split is refused. A write-side read, so it sees a round started a moment ago.
     */
    @Transactional(readOnly = true)
    public boolean isRoundLocked(long raceId) {
        Race race = raceRepository.getOrThrow(raceId);
        Round round = roundRepository.getOrThrow(race.getRoundId());
        return roundRepository.findByEventIdOrderBySequenceInEvent(round.getEventId()).stream()
                .anyMatch(later -> later.getSequenceInEvent() > round.getSequenceInEvent()
                        && later.getStatus() != RoundStatus.PENDING);
    }

    /**
     * Splits lap {@code lapNumber} of a car in a finished heat. Runs on a request thread in one transaction.
     *
     * @param firstPartMs         how long the first of the two new laps is; must be inside the lap
     * @param unlockEarlierRound  the admin's acknowledgement that the heat's round is locked and later grids will not
     *                            change; ignored when the round is open. The caller has already checked the role.
     * @throws StateConflictException   409 if the heat has not finished, the round is locked and not unlocked, or the
     *                                  lap was split already
     * @throws EntityNotFoundException  404 if the heat has no stored result, or the car has no such lap
     * @throws IllegalArgumentException 400 if {@code firstPartMs} is not inside the lap
     */
    public LapSplit split(long raceId, long entryId, int lapNumber, long firstPartMs, String reason,
                          boolean unlockEarlierRound, long actingUserId) {
        Race race = raceRepository.getOrThrow(raceId);
        if (race.getStatus() != RaceStatus.FINISHED) {
            throw new StateConflictException("A lap can only be split once the heat has finished");
        }
        if (isRoundLocked(raceId) && !unlockEarlierRound) {
            throw new StateConflictException(
                    "A later round has started, so this round is locked. An admin can unlock it");
        }
        long originalLapMs = timedLapMs(raceId, entryId, lapNumber);
        if (firstPartMs <= 0 || firstPartMs >= originalLapMs) {
            throw new IllegalArgumentException("The split must fall inside the lap, which is " + originalLapMs + " ms");
        }
        if (lapSplitRepository.existsByRaceIdAndEntryIdAndLapNumber(raceId, entryId, lapNumber)) {
            throw new StateConflictException("That lap has been split already");
        }

        LapSplit split = new LapSplit();
        split.setRaceId(raceId);
        split.setEntryId(entryId);
        split.setLapNumber(lapNumber);
        split.setFirstPartMs(firstPartMs);
        split.setOriginalLapMs(originalLapMs);
        split.setReason(reason == null ? "" : reason.strip());
        split.setActingUserId(actingUserId);
        split.setActingUserName(officialName(actingUserId));
        split.setSplitAt(clock.instant());
        lapSplitRepository.save(split);

        eventPublisher.publishEvent(new FinishedRaceCorrected(raceId));
        return split;
    }

    /** A restarted heat runs again, so its splits belong to a run that no longer exists. */
    @EventListener
    public void onRaceRestarted(RaceRestartedEvent event) {
        lapSplitRepository.deleteByRaceId(event.raceId());
    }

    /** The timed length of the car's lap from the stored lap history. */
    private long timedLapMs(long raceId, long entryId, int lapNumber) {
        ResultSnapshot snapshot = resultSnapshotRepository.findByRaceId(raceId)
                .orElseThrow(() -> new EntityNotFoundException("Race " + raceId + " has no stored result"));
        return snapshotJson.lapHistory(raceId, snapshot.getLapHistoryJson()).stream()
                .filter(l -> l.entryId() == entryId && l.lapNumber() == lapNumber && l.lapTimeMs() != null)
                .map(ResultSnapshotDto.PositionAtLap::lapTimeMs)
                .findFirst()
                .orElseThrow(() -> new EntityNotFoundException(
                        "Entry " + entryId + " has no lap " + lapNumber + " in race " + raceId));
    }

    private String officialName(long userId) {
        return userRepository.findById(userId)
                .map(u -> {
                    String name = (u.getFirstName() != null ? u.getFirstName() + " " : "")
                                + (u.getLastName() != null ? u.getLastName() : "");
                    return name.isBlank() ? u.getEmail() : name.trim();
                })
                .orElse("Unknown");
    }
}
