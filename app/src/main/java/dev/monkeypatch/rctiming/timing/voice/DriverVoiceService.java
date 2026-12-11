package dev.monkeypatch.rctiming.timing.voice;

import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import dev.monkeypatch.rctiming.timing.TimingRowsSentEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The driver voice experiment (#1007): turns each live timing table into spoken cues for each driver's earpiece and
 * publishes them on {@code /topic/event/{eventId}/driver-cues}. The topic is per event so a driver's phone subscribes
 * once for the whole meeting and hears every heat and final that driver is in.
 *
 * <p>It does nothing unless the {@code driverVoice} experiment switch is on (read on every table, so switching it
 * takes effect at once) and the race director has not turned voice off for the race. The per-race off switch is kept in
 * memory, so a restart turns voice back on for every race. Runs on the thread that sends the table (the timing
 * thread or a request thread), under that race's send lock, so one race's tables arrive in order; it reads the
 * database only to find a race's event once and, every couple of seconds, the experiment switch. A failure is logged and the race carries on.
 */
@Service
public class DriverVoiceService {

    /** The experimental switch that turns the whole feature on. */
    public static final String EXPERIMENT_KEY = "driverVoice";

    private static final Logger log = LoggerFactory.getLogger(DriverVoiceService.class);

    private final ExperimentalSettingsService experiments;
    private final LiveTimingHub hub;
    private final RaceRepository raceRepository;
    private final RoundRepository roundRepository;
    private final Clock clock;

    /** How long the experiment switch is remembered, so a table does not read the settings from the database. */
    private static final long SWITCH_CACHE_MS = 2_000;

    private final Map<Long, DriverCueBuilder> builders = new ConcurrentHashMap<>();
    private volatile long switchReadAtMs = -1;
    private volatile boolean switchOn;
    private final Map<Long, Long> eventOfRace = new ConcurrentHashMap<>();
    private final Set<Long> raceOff = ConcurrentHashMap.newKeySet();

    @Autowired
    public DriverVoiceService(ExperimentalSettingsService experiments, LiveTimingHub hub,
                              RaceRepository raceRepository, RoundRepository roundRepository) {
        this(experiments, hub, raceRepository, roundRepository, Clock.systemUTC());
    }

    DriverVoiceService(ExperimentalSettingsService experiments, LiveTimingHub hub, RaceRepository raceRepository,
                       RoundRepository roundRepository, Clock clock) {
        this.experiments = experiments;
        this.hub = hub;
        this.raceRepository = raceRepository;
        this.roundRepository = roundRepository;
        this.clock = clock;
    }

    /** Works out and sends the cues for a table that was just sent to the boards. */
    @EventListener
    public void onRowsSent(TimingRowsSentEvent event) {
        long raceId = event.raceId();
        try {
            if (!experimentOn()) {
                builders.remove(raceId);
                return;
            }
            DriverCueBuilder builder = builders.computeIfAbsent(raceId, id -> new DriverCueBuilder());
            // The builder still reads the table while voice is off for the race, so it does not speak old news on
            // the next lap after the director turns it back on.
            List<DriverCue> cues = builder.advance(event.rows(), clock.millis());
            if (raceOff.contains(raceId) || cues.isEmpty()) {
                return;
            }
            long eventId = eventIdOf(raceId);
            cues.forEach(cue -> hub.broadcastDriverCue(eventId, cue));
        } catch (RuntimeException e) {
            log.warn("Driver voice cues for race {} failed: {}", raceId, e.toString());
        }
    }

    /** Forgets a race's working state once it is over. */
    @EventListener
    public void onRaceStatusChanged(RaceStatusChangedEvent event) {
        if (event.getNewStatus() == RaceStatus.FINISHED) {
            builders.remove(event.getRaceId());
            eventOfRace.remove(event.getRaceId());
            raceOff.remove(event.getRaceId());
        }
    }

    /** Whether cues are being sent for the race: the experiment is on and the director has not turned it off. */
    public boolean isEnabled(long raceId) {
        return experimentOn() && !raceOff.contains(raceId);
    }

    /**
     * Turns spoken cues on or off for one race (in memory only). Called from the race control controller, on a request
     * thread; no transaction.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if there is no such race (HTTP 404)
     */
    public void setRaceEnabled(long raceId, boolean enabled) {
        raceRepository.requireExists(raceId);
        if (enabled) {
            raceOff.remove(raceId);
        } else {
            raceOff.add(raceId);
        }
    }

    /**
     * Whether the experiment is on, read from the settings at most every {@value #SWITCH_CACHE_MS} ms: this runs for
     * every table on the timing thread, which should not touch the database each time. A switch change takes effect
     * within that time.
     */
    private boolean experimentOn() {
        long now = clock.millis();
        if (switchReadAtMs < 0 || now - switchReadAtMs >= SWITCH_CACHE_MS) {
            switchOn = experiments.isOn(EXPERIMENT_KEY);
            switchReadAtMs = now;
        }
        return switchOn;
    }

    private long eventIdOf(long raceId) {
        return eventOfRace.computeIfAbsent(raceId, id -> {
            Race race = raceRepository.getOrThrow(id);
            return roundRepository.getOrThrow(race.getRoundId()).getEventId();
        });
    }
}
