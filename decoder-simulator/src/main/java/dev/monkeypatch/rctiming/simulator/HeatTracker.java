package dev.monkeypatch.rctiming.simulator;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Decides what a fake decoder sends for the heat RCTC says is on the track, for {@link FollowMode}. It is told the
 * heat now and then ({@link #update}) and asked what is due ({@link #drain}); it holds no clock, thread or I/O, so
 * tests drive it with plain numbers.
 *
 * <p>What it does with the heat's status, which is all RCTC's read API shows (it does not say which car has been
 * called, so the grid call stands for that):
 * <ul>
 *   <li>{@code GRID}: the cars are loaded with each entry's transponder (the secondary now and then), and most cross
 *       the loop once on their warm-up lap, at random times soon after.</li>
 *   <li>{@code RUNNING}: the cars set off in grid order, a second or so apart, then lap as {@link RealisticCar} does.
 *       Rarely a car goes early and crosses well before its turn, which in a staggered start is a jump start.</li>
 *   <li>{@code STOPPED}: nothing is sent; on resume each car crosses after the time it had left to the line when
 *       the race stopped, so none bunch up or are lost.</li>
 *   <li>Anything else, or a different race: the cars are dropped.</li>
 * </ul>
 * Warm-up and ghost reads still waiting when a race stops are dropped. The entries are loaded once when a race
 * is first seen, so an entry added later is not picked up, and a race first seen already stopped has no staggered
 * start. Not thread safe: {@link FollowMode} calls it from one thread.
 */
final class HeatTracker {

    /** What RCTC says is on the track: the race, its status name and each entry's transponders. */
    record Heat(long raceId, String status, List<List<String>> entries) {
    }

    /** One passing the decoder should send, with the car it is for. */
    record Emission(String transponder, RealisticCar.Read read) {
    }

    /** Share of cars that cross on the warm-up lap. */
    static final double WARM_UP_SHARE = 0.9;
    /** Share of cars that go early at the start. */
    static final double JUMP_START_SHARE = 0.03;
    /** Share of entries that run on their secondary transponder, where they have one. */
    static final double SECONDARY_SHARE = 0.1;

    private final long intervalMs;
    private final double jumpStartShare;
    private final Random rng;
    private long raceId = -1;
    private String status = "";
    private final List<RealisticCar> cars = new ArrayList<>();
    private final List<Emission> pending = new ArrayList<>();

    /**
     * @param intervalMs a typical lap time, ms
     * @param rng        randomness for the heat
     */
    HeatTracker(long intervalMs, Random rng) {
        this(intervalMs, rng, JUMP_START_SHARE);
    }

    /**
     * @param intervalMs     a typical lap time, ms
     * @param rng            randomness for the heat
     * @param jumpStartShare the share of cars that go early at the start, 0 to 1
     */
    HeatTracker(long intervalMs, Random rng, double jumpStartShare) {
        this.jumpStartShare = jumpStartShare;
        this.intervalMs = intervalMs;
        this.rng = rng;
    }

    /** The race now loaded, or -1 for none. */
    long raceId() {
        return raceId;
    }

    /** How many cars are loaded. */
    int carCount() {
        return cars.size();
    }

    /**
     * Applies what RCTC says is on the track.
     *
     * @param heat the heat on the track, or {@code null} if there is none
     * @param nowMs the time, epoch ms
     */
    void update(Heat heat, double nowMs) {
        if (heat == null || !isLive(heat.status())) {
            clear();
            return;
        }
        if (heat.raceId() != raceId) {
            clear();
            raceId = heat.raceId();
            load(heat, nowMs);
        }
        String now = heat.status();
        if (!now.equals(status)) {
            if (now.equals("RUNNING") && status.equals("STOPPED")) {
                cars.forEach(car -> car.resumeAt(nowMs));
                pending.clear();
            } else if (now.equals("RUNNING")) {
                setOff(nowMs);
            } else if (now.equals("STOPPED")) {
                cars.forEach(car -> car.pauseAt(nowMs));
            }
            status = now;
        }
    }

    /** Everything due at {@code nowMs}, oldest first. */
    List<Emission> drain(double nowMs) {
        List<Emission> due = new ArrayList<>();
        if (status.equals("GRID")) {
            pending.removeIf(e -> {
                boolean isDue = e.read().timeMs() <= nowMs;
                if (isDue) {
                    due.add(e);
                }
                return isDue;
            });
        } else if (status.equals("RUNNING")) {
            for (RealisticCar car : cars) {
                while (car.nextCrossingMs() <= nowMs) {
                    RealisticCar.Read read = car.cross();
                    due.add(new Emission(car.transponder, read));
                    if (car.wantsGhost()) {
                        pending.add(new Emission(car.transponder, car.ghostAfter(read.timeMs())));
                    }
                }
            }
            pending.removeIf(e -> {
                boolean isDue = e.read().timeMs() <= nowMs;
                if (isDue) {
                    due.add(e);
                }
                return isDue;
            });
        }
        due.sort((a, b) -> Double.compare(a.read().timeMs(), b.read().timeMs()));
        return due;
    }

    private static boolean isLive(String status) {
        return status.equals("GRID") || status.equals("RUNNING") || status.equals("STOPPED");
    }

    private void clear() {
        raceId = -1;
        status = "";
        cars.clear();
        pending.clear();
    }

    private void load(Heat heat, double nowMs) {
        for (List<String> transponders : heat.entries()) {
            if (transponders.isEmpty()) {
                continue;
            }
            String number = transponders.size() > 1 && rng.nextDouble() < SECONDARY_SHARE
                    ? transponders.get(1) : transponders.get(0);
            RealisticCar car = new RealisticCar(number, intervalMs, nowMs, new Random(rng.nextLong()))
                    .forShortHeat();
            cars.add(car);
            if (rng.nextDouble() < WARM_UP_SHARE) {
                double at = nowMs + 3_000 + rng.nextDouble() * 20_000;
                pending.add(new Emission(number, car.readAt(at)));
            }
        }
    }

    private void setOff(double nowMs) {
        pending.clear();
        for (int i = 0; i < cars.size(); i++) {
            RealisticCar car = cars.get(i);
            boolean early = rng.nextDouble() < jumpStartShare;
            // Cars cross the line in grid order, about a second apart; an early one is first across, well before its turn
            double at = early
                    ? nowMs + 200 + rng.nextDouble() * 500
                    : nowMs + 1_500 + i * 600 + rng.nextDouble() * 800;
            car.startAt(at);
        }
    }
}
