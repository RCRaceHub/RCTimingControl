package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.IllegalStateTransitionException;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.timing.LapTimingService;
import dev.monkeypatch.rctiming.timing.LiveRaceState;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Hand lap counting (#956): the race director taps a car as it crosses the line and the lap is counted beside the
 * decoder's, for a whole race with no decoder or for a few cars in a timed one. Each tap goes to the single timing
 * thread, so it is handled in order with decoder passings; this class waits for the answer so the tap page can tell
 * the counter whether it counted. Laps counted by hand count for laps and position, not best or average lap.
 *
 * <p>Runs on a request thread. It holds no transaction while it waits for the timing thread; each change is audited
 * in a transaction of its own afterwards.
 */
@Service
public class ManualLapService {

    private static final long WAIT_SECONDS = 5;

    private final RaceRepository raceRepository;
    private final LapTimingService lapTimingService;
    private final AuditService audit;
    private final Executor timingExecutor;
    private final Clock clock;

    @Autowired
    public ManualLapService(RaceRepository raceRepository, LapTimingService lapTimingService, AuditService audit,
                            @Qualifier("timingExecutor") Executor timingExecutor) {
        this(raceRepository, lapTimingService, audit, timingExecutor, Clock.systemUTC());
    }

    ManualLapService(RaceRepository raceRepository, LapTimingService lapTimingService, AuditService audit,
                     Executor timingExecutor, Clock clock) {
        this.raceRepository = raceRepository;
        this.lapTimingService = lapTimingService;
        this.audit = audit;
        this.timingExecutor = timingExecutor;
        this.clock = clock;
    }

    /**
     * Counts a lap for a car now. A tap the decoder or an earlier tap has just counted comes back as
     * {@code DUPLICATE} and changes nothing.
     *
     * @throws EntityNotFoundException         (404) if the race or the car in it does not exist
     * @throws IllegalStateTransitionException (409) if the race is not running
     */
    public Tap count(long raceId, long entryId, long actingUserId) {
        Race race = raceRepository.getOrThrow(raceId);
        if (race.getStatus() != RaceStatus.RUNNING) {
            throw new IllegalStateTransitionException("Laps can only be counted by hand while the race is running");
        }
        if (!lapTimingService.hasEntry(raceId, entryId)) {
            throw new EntityNotFoundException("Entry " + entryId + " is not in race " + raceId);
        }
        // The tap is stamped when the timing thread reaches it, not when the request arrived, so a tap that waited
        // behind decoder passings is never dated before one already applied
        LiveRaceState.ManualTap tap = onTimingThread(() -> lapTimingService.countManualLap(raceId, entryId,
                        TimeUnit.MILLISECONDS.toMicros(clock.millis())))
                .orElseThrow(() -> new IllegalStateTransitionException("The race has finished"));
        if (tap.outcome() == LiveRaceState.ManualOutcome.COUNTED) {
            audit.entry(Actor.official(actingUserId), "MANUAL_LAP_COUNTED").entity("race_entry", entryId)
                    .race(raceId)
                    .summary("Counted lap " + tap.lapsAfter() + " by hand for " + view(raceId, tap).driver())
                    .recordStandalone();
        }
        return view(raceId, tap);
    }

    /**
     * Takes back the latest counted hand tap.
     *
     * @throws IllegalStateTransitionException (409) if there is none to take back, or the car has moved on from it
     */
    public Tap undo(long raceId, Long expectedTapId, long actingUserId) {
        raceRepository.getOrThrow(raceId);
        LiveRaceState.ManualTap tap = onTimingThread(() -> lapTimingService.undoManualLap(raceId, expectedTapId))
                .orElseThrow(() -> new IllegalStateTransitionException(
                        "That hand-counted lap cannot be taken back: it is no longer the latest, the car has moved on, "
                                + "or the race has finished"));
        Tap view = view(raceId, tap);
        audit.entry(Actor.official(actingUserId), "MANUAL_LAP_UNDONE").entity("race_entry", tap.entryId())
                .race(raceId)
                .summary("Took back a hand-counted lap for " + view.driver())
                .recordStandalone();
        return view;
    }

    /** The hand taps of the race so far, newest last. Empty for a race with no live timing. */
    public List<Tap> taps(long raceId) {
        raceRepository.getOrThrow(raceId);
        return lapTimingService.manualTapsOf(raceId).stream().map(t -> view(raceId, t)).toList();
    }

    /** A hand tap with the car's number and the driver's name, as live timing knows them. */
    public record Tap(LiveRaceState.ManualTap tap, String carNumber, String driver) {
    }

    /** Uses the live state only if there still is one: a tap that flagged the last car may have released it. */
    private Tap view(long raceId, LiveRaceState.ManualTap tap) {
        return lapTimingService.peek(raceId)
                .map(state -> new Tap(tap, state.entryCarNumber(tap.entryId()), state.entryName(tap.entryId())))
                .orElseGet(() -> new Tap(tap, null, null));
    }

    private <T> T onTimingThread(Supplier<T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        timingExecutor.execute(() -> {
            if (result.isCancelled()) {
                return; // The request gave up waiting: a late tap must not count behind the counter's back
            }
            try {
                result.complete(work.get());
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        });
        try {
            return result.get(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while counting a lap", e);
        } catch (TimeoutException e) {
            result.cancel(false);
            throw new IllegalStateException("Timing did not answer in " + WAIT_SECONDS + " seconds", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new CompletionException(e.getCause());
        }
    }
}
