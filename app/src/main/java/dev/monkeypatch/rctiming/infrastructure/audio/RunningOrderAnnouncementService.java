package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.timing.dto.AudioMessage;
import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.competitor.SpeechName;
import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.persistence.AfterCommit;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import dev.monkeypatch.rctiming.timing.dto.LiveTimingRowDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Broadcasts the current running order to the race audio STOMP topic at regular intervals (AUDIO-06).
 * <p>
 * Interval schedule, from the club's {@code audioSettings.tuning} (#299):
 * <ul>
 *   <li>Early in a race (the first 10 minutes unless changed): every 2 minutes unless changed</li>
 *   <li>After that: every 5 minutes unless changed</li>
 * </ul>
 * Names are spoken as the competitor's spoken name when set (#119).
 * Each call names the top {@code audioSettings.runningOrderPercent} of the drivers (50% by default, rounded up),
 * or all of them when the race has {@code runningOrderAllUpTo} drivers or fewer (5 by default).
 * <p>
 * The service registers/deregisters races via {@link RaceStatusChangedEvent}:
 * RUNNING → starts tracking; STOPPED/FINISHED → stops tracking.
 */
@Service
public class RunningOrderAnnouncementService {

    private static final Logger log = LoggerFactory.getLogger(RunningOrderAnnouncementService.class);

    private final RaceRepository raceRepository;
    private final ClubProfileService clubProfileService;
    private final LiveTimingHub liveTimingHub;
    private final LapTimingService lapTimingService;
    private final EntryRepository entryRepository;
    private final CompetitorRepository competitorRepository;

    /** raceId → race start time (when RUNNING state was entered) */
    private final Map<Long, Instant> raceStartTimes = new ConcurrentHashMap<>();
    /** raceId → last announcement time */
    private final Map<Long, Instant> lastAnnouncementTimes = new ConcurrentHashMap<>();

    private final Clock clock;

    @Autowired
    public RunningOrderAnnouncementService(RaceRepository raceRepository,
                                           ClubProfileService clubProfileService,
                                           LiveTimingHub liveTimingHub,
                                           LapTimingService lapTimingService,
                                           EntryRepository entryRepository,
                                           CompetitorRepository competitorRepository) {
        this(raceRepository, clubProfileService, liveTimingHub, lapTimingService, entryRepository,
             competitorRepository, Clock.systemUTC());
    }

    RunningOrderAnnouncementService(RaceRepository raceRepository,
                                    ClubProfileService clubProfileService,
                                    LiveTimingHub liveTimingHub,
                                    LapTimingService lapTimingService,
                                    EntryRepository entryRepository,
                                    CompetitorRepository competitorRepository,
                                    Clock clock) {
        this.raceRepository = raceRepository;
        this.clubProfileService = clubProfileService;
        this.liveTimingHub = liveTimingHub;
        this.lapTimingService = lapTimingService;
        this.entryRepository = entryRepository;
        this.competitorRepository = competitorRepository;
        this.clock = clock;
    }

    /** Outbound STOMP message payload for running-order announcements: {@code positions} are spoken names, best first. */
    public record RunningOrderAnnouncement(
            String type,
            List<String> positions
    ) implements AudioMessage {}

    /**
     * Listens for RUNNING transitions to start tracking; STOPPED/FINISHED to stop. Runs synchronously in the race
     * command's transaction, but only registers the change after it commits.
     */
    @EventListener
    public void onRaceStatusChanged(RaceStatusChangedEvent event) {
        // After the commit, so a command that rolls back does not start or stop announcements for a race whose
        // state did not change
        if (event.getNewStatus() == RaceStatus.RUNNING) {
            AfterCommit.run(() -> onRaceStarted(event.getRaceId()));
        } else if (event.getNewStatus() == RaceStatus.STOPPED
                || event.getNewStatus() == RaceStatus.FINISHED) {
            AfterCommit.run(() -> onRaceStopped(event.getRaceId()));
        }
    }

    /**
     * Register a race as started — begins tracking for interval announcements.
     */
    public void onRaceStarted(Long raceId) {
        Instant now = Instant.now(clock);
        raceStartTimes.put(raceId, now);
        lastAnnouncementTimes.put(raceId, now);
        log.info("Race {} started — running order announcements enabled", raceId);
    }

    /**
     * Deregister a race — stops interval announcements.
     */
    public void onRaceStopped(Long raceId) {
        raceStartTimes.remove(raceId);
        lastAnnouncementTimes.remove(raceId);
        log.info("Race {} stopped — running order announcements disabled", raceId);
    }

    /**
     * Checks every 10 seconds whether any tracked race is due for a running-order announcement. Runs on a scheduler
     * thread. A tracked race that is no longer running in the database is dropped here, which also covers a stop the
     * event listener missed. The intervals are measured in server time ({@link Instant#now()}) from the moment the
     * race started running, not from the race clock.
     */
    @Scheduled(fixedRate = 10_000)
    public void checkAndAnnounce() {
        if (raceStartTimes.isEmpty()) {
            return;
        }

        Instant now = Instant.now(clock);
        ClubAudioSettings settings = clubProfileService.audioSettings();
        ClubAudioSettings.Tuning tuning = settings.tuning();
        Duration initialPeriod = Duration.ofMinutes(tuning.runningOrderEarlyPeriodMinutes());
        Duration initialInterval = Duration.ofMinutes(tuning.runningOrderEarlyEveryMinutes());
        Duration laterInterval = Duration.ofMinutes(tuning.runningOrderLaterEveryMinutes());

        for (Map.Entry<Long, Instant> entry : raceStartTimes.entrySet()) {
            Long raceId = entry.getKey();
            Instant startTime = entry.getValue();
            Instant lastAnnouncement = lastAnnouncementTimes.get(raceId);

            // Verify race is still RUNNING
            Race race = raceRepository.findById(raceId).orElse(null);
            if (race == null || race.getStatus() != RaceStatus.RUNNING) {
                onRaceStopped(raceId);
                continue;
            }

            // Determine which interval applies (early period vs. thereafter)
            Duration elapsed = Duration.between(startTime, now);
            Duration interval = elapsed.compareTo(initialPeriod) < 0 ? initialInterval : laterInterval;

            // Check if enough time has passed since the last announcement
            Duration sinceLast = Duration.between(lastAnnouncement, now);
            if (sinceLast.compareTo(interval) >= 0) {
                broadcastRunningOrder(raceId, settings);
                lastAnnouncementTimes.put(raceId, now);
            }
        }
    }

    /**
     * Sends the top of the live running order to {@code /topic/race/{id}/audio} for the browsers running race control
     * to speak; the server makes no sound itself. Sends nothing for a race with no live timing yet.
     */
    private void broadcastRunningOrder(Long raceId, ClubAudioSettings settings) {
        Optional<LiveRaceState> stateOpt = lapTimingService.peek(raceId);
        if (stateOpt.isEmpty()) {
            return;
        }

        List<LiveTimingRowDto> rows = stateOpt.get().calculatePositions();
        if (rows.isEmpty()) {
            return;
        }

        int count = settings.runningOrderCount(rows.size());
        List<String> everyone = rows.stream().map(this::spokenNameOf).toList();
        ClubAudioSettings.NameStyle style = settings.tuning().voice().nameStyle("runningOrder", false);
        List<String> positions = rows.stream()
                .sorted(Comparator.comparingInt(LiveTimingRowDto::position))
                .limit(count)
                .map(this::spokenNameOf)
                .map(name -> style == ClubAudioSettings.NameStyle.FIRST ? SpokenNames.name(style, name, everyone) : name)
                .map(SpokenAbbreviations::expand)
                .toList();

        RunningOrderAnnouncement announcement = new RunningOrderAnnouncement("running-order", positions);
        liveTimingHub.broadcastAudioCue(raceId, announcement);
        log.debug("Broadcast running order for race {}: top {} of {} — {}", raceId, count, rows.size(), positions);
    }

    /** What to say for a row: the competitor's spoken name (#119), else their tidied name (#120). */
    private String spokenNameOf(LiveTimingRowDto row) {
        return entryRepository.findById(row.entryId())
                .map(Entry::getCompetitorId)
                .flatMap(competitorRepository::findById)
                .map(Competitor::speechName)
                .orElseGet(() -> SpeechName.tidy(row.driverName()));
    }

    /**
     * Returns an unmodifiable snapshot of tracked race IDs (for testing).
     */
    public Map<Long, Instant> getRaceStartTimes() {
        return Collections.unmodifiableMap(raceStartTimes);
    }
}
