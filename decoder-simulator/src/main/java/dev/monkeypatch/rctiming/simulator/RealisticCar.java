package dev.monkeypatch.rctiming.simulator;

import java.util.Random;

/**
 * One simulated car for {@link RealisticMode}: how it laps and how well the decoder hears it. The numbers come from
 * the shape of real RC-4 recordings from a club track (clean laps with a long tail of slow ones, cars that leave the
 * track for minutes, transponders that are read strongly or weakly, and the odd ghost read just after a real one),
 * not from any single recording. No real transponder number or name is used.
 *
 * <p>Pure and deterministic for a seed; it holds no clock and no thread. {@link RealisticMode} asks it for the
 * time of the next crossing and what the decoder reports for it.
 */
final class RealisticCar {

    /** What the decoder reports for one crossing. */
    record Read(double timeMs, int hits, int strength, boolean ghost) {
    }

    /** About this share of laps is slow (a spin, a flip, a marshal). */
    static final double SLOW_LAP_SHARE = 0.06;
    /** About this share of laps ends with the car leaving the track for a while (pits, bench, broken). */
    static final double OFF_TRACK_SHARE = 0.02;
    /** Share of crossings that also produce a ghost read shortly after. */
    static final double GHOST_SHARE = 0.015;

    final String transponder;
    private final Random rng;
    private final long intervalMs;
    private final double paceFactor;
    private final double lapSdShare;
    private final double strengthMean;
    private final double strengthSd;
    private final double hitsMean;
    private final double weakShare;
    private double nextCrossingMs;

    /**
     * @param transponder the transponder number the car sends
     * @param intervalMs  the track's typical lap time, ms
     * @param firstMs     when the car first crosses, epoch ms
     * @param rng         this car's own randomness
     */
    RealisticCar(String transponder, long intervalMs, double firstMs, Random rng) {
        this.transponder = transponder;
        this.rng = rng;
        this.intervalMs = intervalMs;
        // Pace varies about 10% either way, and cars differ in how steady they are (sd 8% to 30% of a lap)
        this.paceFactor = 0.9 + rng.nextDouble() * 0.25;
        this.lapSdShare = 0.08 + rng.nextDouble() * 0.22;
        // Some transponders are read strongly and steadily; most are patchier
        boolean steady = rng.nextInt(4) == 0;
        this.strengthMean = steady ? 155 + rng.nextInt(10) : 135 + rng.nextInt(80);
        this.strengthSd = steady ? 10 + rng.nextInt(8) : 35 + rng.nextInt(30);
        this.hitsMean = steady ? 85 + rng.nextInt(25) : 90 + rng.nextInt(180);
        this.weakShare = steady ? 0.03 : 0.15 + rng.nextDouble() * 0.12;
        this.nextCrossingMs = firstMs + intervalMs * paceFactor * rng.nextDouble();
    }

    /** When this car next crosses, epoch ms. */
    double nextCrossingMs() {
        return nextCrossingMs;
    }

    /**
     * Returns the read for the pending crossing and schedules the lap after it.
     *
     * @return the read, its {@code timeMs} being the crossing
     */
    Read cross() {
        double at = nextCrossingMs;
        double lap = intervalMs * paceFactor * (1.0 + rng.nextGaussian() * lapSdShare);
        double roll = rng.nextDouble();
        if (roll < OFF_TRACK_SHARE) {
            lap += 60_000 + rng.nextDouble() * 540_000;
        } else if (roll < OFF_TRACK_SHARE + SLOW_LAP_SHARE) {
            lap *= 1.5 + rng.nextDouble() * 2.5;
        }
        nextCrossingMs = at + Math.max(intervalMs * 0.45, lap);
        return read(at, false);
    }

    /** Sets when this car next crosses, epoch ms: used by {@link HeatTracker} for a heat's start. */
    void startAt(double ms) {
        nextCrossingMs = ms;
    }

    /** Delays the next crossing, as when a race is stopped and resumed. */
    void shift(double ms) {
        nextCrossingMs += ms;
    }

    /** A read of this car at {@code at} that does not move its lap schedule: a warm-up lap crossing. */
    Read readAt(double at) {
        return read(at, false);
    }

    /** A ghost read of this car, 2.5 to 5 seconds after {@code realMs}: few hits and a weak signal. */
    Read ghostAfter(double realMs) {
        return new Read(realMs + 2_500 + rng.nextDouble() * 2_500, 2 + rng.nextInt(9), 60 + rng.nextInt(40), true);
    }

    /** Whether this crossing also gets a ghost read. */
    boolean wantsGhost() {
        return rng.nextDouble() < GHOST_SHARE;
    }

    private Read read(double at, boolean ghost) {
        boolean weak = rng.nextDouble() < weakShare;
        int strength;
        int hits;
        if (weak) {
            strength = 60 + rng.nextInt(40);
            hits = 2 + rng.nextInt(15);
        } else {
            strength = (int) Math.round(Math.min(214, Math.max(100, strengthMean + rng.nextGaussian() * strengthSd)));
            hits = (int) Math.round(Math.min(408, Math.max(8, hitsMean * (0.6 + rng.nextDouble() * 0.8))));
        }
        return new Read(at, hits, strength, ghost);
    }
}
