package dev.monkeypatch.rctiming.timing;

import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RaceStatusChangedEvent;
import dev.monkeypatch.rctiming.timing.battle.BattleCarDto;
import dev.monkeypatch.rctiming.timing.battle.BattleGroupDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chooses the car the streaming overlay's lower third features (#533, #969) and sends it on
 * {@code /topic/race/{raceId}/featured}, so the overlay only shows what it is told.
 * <p>
 * Two things bring a car up. The race director's pick ({@link #feature}) goes out at once, and replaces whatever is
 * showing. A battle ({@link #onBattlesAdvanced}) brings up the leader of the first group that has a car in the top
 * {@value #TOP_PLACES} places, once a lap has been counted in a running race, but never while a pick is still on
 * screen, and not for a car it brought up in the last {@value #COOLDOWN_SECONDS} seconds after it left the screen.
 * Each frame says its {@code source} ({@code director} or {@code battle}) and how long to keep it up, so an overlay
 * set to show only one kind ignores the other and needs no timings of its own.
 * <p>
 * Battle picks run on the timing thread, director picks on a request thread; the state is per race and every method
 * is synchronized. The time comes from the injected clock. Nothing is stored, and a race's state is dropped when it
 * goes back to the grid or finishes.
 */
@Service
public class FeaturedDriverService {

    /** Battles are only worth a lower third when they involve a car in these top places. */
    static final int TOP_PLACES = 3;
    /** How long a lower third stays up. */
    static final long HOLD_MS = 8_000;
    /** How long after a car's lower third has gone before a battle may bring the same car up again. */
    static final long COOLDOWN_SECONDS = 90;

    private final LiveTimingHub hub;
    private final Clock clock;

    /** When the lower third now (or last) showing for each race goes off, in UTC milliseconds. */
    private final Map<Long, Long> shownUntil = new ConcurrentHashMap<>();
    /** For each race, until when each car a battle brought up may not be brought up by a battle again. */
    private final Map<Long, Map<Long, Long>> coolingUntil = new ConcurrentHashMap<>();

    @Autowired
    public FeaturedDriverService(LiveTimingHub hub) {
        this(hub, Clock.systemUTC());
    }

    FeaturedDriverService(LiveTimingHub hub, Clock clock) {
        this.hub = hub;
        this.clock = clock;
    }

    /** The race director's pick: shown at once, ahead of any battle. Runs on a request thread. */
    public synchronized void feature(long raceId, long entryId) {
        shownUntil.put(raceId, clock.millis() + HOLD_MS);
        hub.broadcastFeaturedDriver(raceId, entryId, "director", HOLD_MS);
    }

    /**
     * Brings up a battle's leader when the rules allow it. Runs on the timing thread (or a request thread that changed
     * the order) each time the order is sent.
     */
    @EventListener
    public synchronized void onBattlesAdvanced(BattlesAdvancedEvent event) {
        if (!event.running() || !event.lapCounted()) {
            return;
        }
        long now = clock.millis();
        if (now < shownUntil.getOrDefault(event.raceId(), 0L)) {
            return;
        }
        Long candidate = candidate(event.battles());
        if (candidate == null) {
            return;
        }
        Map<Long, Long> cooling = coolingUntil.computeIfAbsent(event.raceId(), id -> new ConcurrentHashMap<>());
        if (now < cooling.getOrDefault(candidate, 0L)) {
            return;
        }
        shownUntil.put(event.raceId(), now + HOLD_MS);
        cooling.put(candidate, now + HOLD_MS + COOLDOWN_SECONDS * 1000);
        hub.broadcastFeaturedDriver(event.raceId(), candidate, "battle", HOLD_MS);
    }

    /** Forgets a race that goes back to the grid or finishes, so a new run starts with nothing cooling. */
    @EventListener
    public synchronized void onRaceStatusChanged(RaceStatusChangedEvent event) {
        if (event.getNewStatus() == RaceStatus.GRID || event.getNewStatus() == RaceStatus.FINISHED) {
            shownUntil.remove(event.getRaceId());
            coolingUntil.remove(event.getRaceId());
        }
    }

    /** The leader of the first battle that has a car in the top places, as its cars run front to back. */
    private static Long candidate(List<BattleGroupDto> groups) {
        for (BattleGroupDto group : groups) {
            if (group.cars().stream().anyMatch(car -> car.position() <= TOP_PLACES)) {
                BattleCarDto leader = group.cars().get(0);
                return leader.entryId();
            }
        }
        return null;
    }
}
