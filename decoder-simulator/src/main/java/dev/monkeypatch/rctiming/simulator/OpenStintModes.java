package dev.monkeypatch.rctiming.simulator;

import java.util.List;
import java.util.Random;

/** The simulator's modes for the OpenStint publisher, mirroring {@link GenerativeMode} and {@link TrackMode}. */
final class OpenStintModes {

    private static final long STATUS_EVERY_MS = 1_000;

    private OpenStintModes() {
    }

    /** Synthetic passings with the same pace and lap-time variation as {@link GenerativeMode}; status every second. */
    static void generative(OpenStintPublisher.Feed feed, List<String> transponders, long intervalMs, long jitterMs) {
        Random rng = new Random();
        long startMs = feed.startMs();
        long lastStatusMs = 0;
        int count = Math.max(1, transponders.size());
        double[] pace = GenerativeMode.paceFactors(count, rng);
        double[] next = new double[count];
        for (int i = 0; i < count; i++) {
            next[i] = startMs + intervalMs * pace[i] + i * intervalMs / (double) count;
        }
        while (!Thread.currentThread().isInterrupted()) {
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastStatusMs >= STATUS_EVERY_MS) {
                feed.send(OpenStintLines.status(nowMs - startMs));
                lastStatusMs = nowMs;
            }
            for (int i = 0; i < transponders.size(); i++) {
                if (nowMs >= next[i]) {
                    feed.send(OpenStintLines.passing(Math.round(next[i] - startMs), transponders.get(i)));
                    next[i] += GenerativeMode.nextLapMs(intervalMs, pace[i], jitterMs, rng);
                    if (next[i] < nowMs) {
                        next[i] = nowMs + intervalMs * pace[i];
                    }
                }
            }
            Rc4Lines.pause(20);
        }
    }

    /**
     * The crossings of one loop of a shared track, held back {@code delayMs} before sending; status every second.
     * Like {@link TrackMode}, only crossings from the moment this publisher started are sent, and each loop's clock
     * counts from its own start, as separate decoders' would.
     */
    static void trackLoop(OpenStintPublisher.Feed feed, TrackSimulation track, int loop, long delayMs) {
        long startMs = feed.startMs();
        long lastStatusMs = 0;
        double sentUpTo = startMs;
        while (!Thread.currentThread().isInterrupted()) {
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastStatusMs >= STATUS_EVERY_MS) {
                feed.send(OpenStintLines.status(nowMs - startMs));
                lastStatusMs = nowMs;
            }
            double due = nowMs - delayMs;
            for (TrackSimulation.Crossing crossing : track.crossings(loop, sentUpTo, due)) {
                feed.send(OpenStintLines.passing(Math.round(crossing.timeMs() - startMs), crossing.transponder()));
            }
            sentUpTo = Math.max(sentUpTo, due);
            Rc4Lines.pause(20);
        }
    }
}
