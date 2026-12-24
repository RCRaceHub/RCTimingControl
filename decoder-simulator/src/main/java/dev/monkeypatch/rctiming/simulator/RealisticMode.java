package dev.monkeypatch.rctiming.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * A generative mode that behaves like the decoder at a real club track. It sends RC-4 text with what recordings of
 * real races show and {@link GenerativeMode} does not: each car has its own signal strength and hit count, some
 * reads are weak, a crossing is sometimes followed by a ghost read a few seconds later, laps have a long tail of slow
 * ones, cars leave the track for minutes and come back, and the status line's noise figure drifts. Passings are
 * stamped to the millisecond, and about one in twelve to the nearest 10 ms.
 *
 * <p>Runs on the connection's own thread, one run per client, and stops when the thread is interrupted or a write
 * fails. The CRC is a placeholder (the app does not check it). {@code timeSinceStart} is seconds since this client
 * connected, as in {@link GenerativeMode}.
 */
public final class RealisticMode {

    private static final Logger log = LoggerFactory.getLogger(RealisticMode.class);

    private RealisticMode() {
    }

    /**
     * Sends records until interrupted.
     *
     * @param out          the client's output stream
     * @param transponders the cars
     * @param intervalMs   a typical lap time, ms
     * @param seed         seed for everything random, so a run can be repeated
     * @throws IOException if a write fails
     */
    public static void run(OutputStream out, List<String> transponders, long intervalMs, long seed)
            throws IOException {
        Random rng = new Random(seed);
        long startMs = System.currentTimeMillis();
        List<RealisticCar> cars = new ArrayList<>();
        for (String t : transponders) {
            cars.add(new RealisticCar(t, intervalMs, startMs, new Random(rng.nextLong())));
        }
        PriorityQueue<Pending> ghosts = new PriorityQueue<>((a, b) -> Double.compare(a.read.timeMs(), b.read.timeMs()));
        log.info("[SIMULATOR] RealisticMode: {} transponders, typical lap {} ms", cars.size(), intervalMs);

        long seq = 0;
        long lastStatusMs = startMs;
        int noise = 46 + rng.nextInt(12);
        while (!Thread.currentThread().isInterrupted()) {
            long now = System.currentTimeMillis();
            if (now - lastStatusMs >= 5_000) {
                noise = Math.max(40, Math.min(66, noise + rng.nextInt(5) - 2));
                Rc4Lines.write(out, status(seq++, noise));
                lastStatusMs = now;
            }
            // Due passings, whichever car or ghost is earliest first so the sequence follows time
            while (true) {
                RealisticCar next = null;
                for (RealisticCar car : cars) {
                    if (car.nextCrossingMs() <= now && (next == null || car.nextCrossingMs() < next.nextCrossingMs())) {
                        next = car;
                    }
                }
                Pending ghost = ghosts.peek();
                boolean ghostFirst = ghost != null && ghost.read.timeMs() <= now
                        && (next == null || ghost.read.timeMs() < next.nextCrossingMs());
                if (ghostFirst) {
                    ghosts.poll();
                    Rc4Lines.write(out, passing(seq++, ghost.transponder, ghost.read, startMs, rng));
                } else if (next != null) {
                    RealisticCar.Read read = next.cross();
                    Rc4Lines.write(out, passing(seq++, next.transponder, read, startMs, rng));
                    if (next.wantsGhost()) {
                        ghosts.add(new Pending(next.transponder, next.ghostAfter(read.timeMs())));
                    }
                } else {
                    break;
                }
            }
            Rc4Lines.pause(20);
        }
    }

    private record Pending(String transponder, RealisticCar.Read read) {
    }

    static String status(long seq, int noise) {
        return String.format(Locale.ROOT, "#\t20\t%d\t%d\t0\txDEAD", seq, noise);
    }

    static String passing(long seq, String transponder, RealisticCar.Read read, long startMs, Random rng) {
        double seconds = (read.timeMs() - startMs) / 1000.0;
        boolean coarse = rng.nextInt(12) == 0;
        String time = coarse
                ? String.format(Locale.ROOT, "%.2f", seconds)
                : String.format(Locale.ROOT, "%.3f", seconds);
        return String.format(Locale.ROOT, "@\t20\t%d\t%s\t%s\t%d\t%d\t2\txDEAD", seq, transponder, time, read.hits(),
                read.strength());
    }
}
