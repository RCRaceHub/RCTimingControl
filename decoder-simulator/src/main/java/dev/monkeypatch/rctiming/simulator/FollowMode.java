package dev.monkeypatch.rctiming.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A decoder that follows RCTC: it asks RCTC which heat is on the track and sends passings for that heat's own
 * transponders, warm-up crossings when the heat is on the grid and laps once it runs, with the realistic behaviour of
 * {@link RealisticMode}. When the next heat is called it switches to that heat's cars. See {@link HeatTracker} for
 * what each status does.
 *
 * <p>Polls RCTC every {@value #POLL_MS} ms on its own daemon thread, so a slow answer never delays a passing, and
 * keeps the last heat it saw if RCTC cannot be reached. Runs per client on that client's thread, like the other modes.
 * Only read-scope calls are made to RCTC.
 */
public final class FollowMode {

    private static final Logger log = LoggerFactory.getLogger(FollowMode.class);

    /** How often RCTC is asked which heat is on the track, ms. */
    static final long POLL_MS = 5_000;

    private FollowMode() {
    }

    /**
     * Sends records until interrupted.
     *
     * @param out            the client's output stream
     * @param source         where the heat comes from
     * @param intervalMs     a typical lap time, ms
     * @param seed           seed for everything random
     * @param jumpStartShare the share of cars that go early at each start
     * @throws IOException if a write fails
     */
    static void run(OutputStream out, RctcHeatSource source, long intervalMs, long seed, double jumpStartShare)
            throws IOException {
        Random rng = new Random(seed);
        HeatTracker tracker = new HeatTracker(intervalMs, new Random(rng.nextLong()), jumpStartShare);
        AtomicReference<Object> latest = new AtomicReference<>(Boolean.FALSE);
        Thread poller = new Thread(() -> poll(source, latest), "simulator-follow-poll");
        poller.setDaemon(true);
        poller.start();

        long startMs = System.currentTimeMillis();
        long seq = 0;
        long lastStatusMs = startMs;
        int noise = 46 + rng.nextInt(12);
        try {
            while (!Thread.currentThread().isInterrupted()) {
                long now = System.currentTimeMillis();
                Object seen = latest.getAndSet(Boolean.FALSE);
                if (seen != Boolean.FALSE) {
                    HeatTracker.Heat heat = seen instanceof HeatTracker.Heat h ? h : null;
                    long before = tracker.raceId();
                    tracker.update(heat, now);
                    if (tracker.raceId() != before) {
                        log.info("[SIMULATOR] Following race {} with {} cars", tracker.raceId(), tracker.carCount());
                    }
                }
                if (now - lastStatusMs >= 5_000) {
                    noise = Math.max(40, Math.min(66, noise + rng.nextInt(5) - 2));
                    Rc4Lines.write(out, RealisticMode.status(seq++, noise));
                    lastStatusMs = now;
                }
                for (HeatTracker.Emission e : tracker.drain(now)) {
                    Rc4Lines.write(out, RealisticMode.passing(seq++, e.transponder(), e.read(), startMs, rng));
                }
                Rc4Lines.pause(20);
            }
        } finally {
            poller.interrupt();
        }
    }

    private static void poll(RctcHeatSource source, AtomicReference<Object> latest) {
        boolean warned = false;
        while (!Thread.currentThread().isInterrupted()) {
            try {
                HeatTracker.Heat heat = source.current();
                // A null heat is "nothing on the track": hand over a marker, since the reference's own null is unset
                latest.set(heat == null ? (Object) NO_HEAT : heat);
                warned = false;
            } catch (IOException | RuntimeException e) {
                if (!warned) {
                    log.warn("[SIMULATOR] Cannot read RCTC, keeping the last heat: {}", e.getMessage());
                    warned = true;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Rc4Lines.pause(POLL_MS);
        }
    }

    private static final Object NO_HEAT = new Object();
}
