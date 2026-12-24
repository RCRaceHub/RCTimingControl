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
    /**
     * About this share of laps ends with the car leaving the track for a while (pits, bench, broken). The figure
     * comes from long practice sessions; {@link #forShortHeat} lowers it for a heat of a few minutes.
     */
    static final double OFF_TRACK_SHARE = 0.02;
    /** The share of {@link #forShortHeat}: a car lost for the rest of a short race is rare. */
    static final double HEAT_OFF_TRACK_SHARE = 0.003;
    /** Share of crossings that also produce a ghost read shortly after. */
    static final double GHOST_SHARE = 0.015;

    final String transponder;
    private final Random rng;
    private final long intervalMs;
    private final double paceFactor;
    private final double fastSdShare;
    private final double slowSdShare;
    private final double strengthMean;
    private final double strengthSd;
    private final double hitsMean;
    private final double weakShare;
    private double nextCrossingMs;
    private double offTrackShare = OFF_TRACK_SHARE;
    private double offTrackMinMs = 60_000;
    private double offTrackSpanMs = 540_000;
    private double remainingMs = 500;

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
        // A car's lap times are tight on the fast side (it cannot go much quicker than its best) and spread on the
        // slow side, as in real recordings: the middle half of laps within about 7% under and 17% over the median
        this.fastSdShare = 0.06 + rng.nextDouble() * 0.07;
        this.slowSdShare = 0.12 + rng.nextDouble() * 0.20;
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
        double z = rng.nextGaussian();
        double lap = intervalMs * paceFactor * (1.0 + z * (z < 0 ? fastSdShare : slowSdShare));
        double roll = rng.nextDouble();
        if (roll < offTrackShare) {
            lap += offTrackMinMs + rng.nextDouble() * offTrackSpanMs;
        } else if (roll < offTrackShare + SLOW_LAP_SHARE) {
            lap *= 1.5 + rng.nextDouble() * 2.5;
        }
        nextCrossingMs = at + Math.max(intervalMs * 0.6, lap);
        return read(at, false);
    }

    /**
     * Makes this car behave for a heat of a few minutes: leaving the track is rarer and lasts 15 to 60 seconds, a
     * stop at the marshals' post, not the rest of the race.
     */
    RealisticCar forShortHeat() {
        offTrackShare = HEAT_OFF_TRACK_SHARE;
        offTrackMinMs = 15_000;
        offTrackSpanMs = 45_000;
        return this;
    }

    /** The race stops at {@code nowMs}: remember how far from the line the car is. A car already due crosses half a second to two seconds after the resume. */
    void pauseAt(double nowMs) {
        double left = nextCrossingMs - nowMs;
        // A car already due at the stop crosses a little after the resume, each at its own moment, not all together
        remainingMs = left >= 500 ? left : 500 + rng.nextDouble() * 1_500;
    }

    /** The race resumes at {@code nowMs}: the car crosses after the time it had left when it was stopped. */
    void resumeAt(double nowMs) {
        nextCrossingMs = nowMs + remainingMs;
    }

    /** Sets when this car next crosses, epoch ms: used by {@link HeatTracker} for a heat's start. */
    void startAt(double ms) {
        nextCrossingMs = ms;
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
