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
 *   <li>{@code RUNNING}: the cars set off then lap as {@link RealisticCar} does. In a stagger start each car crosses
 *       just after its own call, and in other starts they set off in grid order, a second or so apart.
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

    /**
     * What RCTC says is on the track.
     *
     * @param raceId            the race
     * @param status            its status name
     * @param entries           each entry's transponders, in grid order
     * @param staggerIntervalMs the gap between one car's call and the next in a stagger start, 0 for any other start
     * @param startLineToLoopMs how long a car takes from the start line to the loop, which RCTC adds to each slot
     * @param startedAtMs       when the race started on this machine's clock, epoch ms, worked out from the race
     *                          clock when the race was first seen running; 0 if not known
     * @param gridSlots         each entry's place in the call order, one per entry, which counts withdrawn entries
     *                          the list leaves out; empty to number the entries in the order given
     */
    record Heat(long raceId, String status, List<List<String>> entries, long staggerIntervalMs,
                long startLineToLoopMs, double startedAtMs, List<Integer> gridSlots) {

        /** A heat whose slots are the entries' places in the list. */
        Heat(long raceId, String status, List<List<String>> entries, long staggerIntervalMs, long startLineToLoopMs,
             double startedAtMs) {
            this(raceId, status, entries, staggerIntervalMs, startLineToLoopMs, startedAtMs, List.of());
        }

        /** A heat that does not start staggered. */
        Heat(long raceId, String status, List<List<String>> entries) {
            this(raceId, status, entries, 0, 0, 0);
        }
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
    /** Each car's place in the call order, parallel to {@code cars}. */
    private final List<Integer> slotOf = new ArrayList<>();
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
                setOff(heat, nowMs);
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
        slotOf.clear();
        pending.clear();
    }

    private void load(Heat heat, double nowMs) {
        for (int entry = 0; entry < heat.entries().size(); entry++) {
            List<String> transponders = heat.entries().get(entry);
            if (transponders.isEmpty()) {
                continue;
            }
            String number = transponders.size() > 1 && rng.nextDouble() < SECONDARY_SHARE
                    ? transponders.get(1) : transponders.get(0);
            RealisticCar car = new RealisticCar(number, intervalMs, nowMs, new Random(rng.nextLong()))
                    .forShortHeat();
            cars.add(car);
            slotOf.add(heat.gridSlots().size() == heat.entries().size() ? heat.gridSlots().get(entry) : entry);
            if (rng.nextDouble() < WARM_UP_SHARE) {
                // Soon after the grid is called, so it is done well before a start the simulator learns of a poll late
                double at = nowMs + 1_000 + rng.nextDouble() * 9_000;
                pending.add(new Emission(number, car.readAt(at)));
            }
        }
    }

    /**
     * Sets the cars off. In a stagger start each car is called on its own slot, the race start plus its place in the
     * grid times the gap (plus the start line to loop time, as RCTC works it), so it crosses just after that; a car
     * that goes early crosses 1.5 to 4 seconds before its slot, which RCTC flags as a jump start. The first car has
     * no slot to be early for. In any other start the cars cross in grid order about 0.6 s apart and an early one is
     * first across.
     */
    private void setOff(Heat heat, double nowMs) {
        pending.clear();
        boolean stagger = heat.staggerIntervalMs() > 0;
        double base = heat.startedAtMs() > 0 ? heat.startedAtMs() : nowMs;
        for (int i = 0; i < cars.size(); i++) {
            RealisticCar car = cars.get(i);
            boolean early = rng.nextDouble() < jumpStartShare;
            double at;
            if (stagger) {
                int place = slotOf.get(i);
                double slot = base + place * (double) heat.staggerIntervalMs() + heat.startLineToLoopMs();
                at = early && place > 0
                        ? slot - 1_500 - rng.nextDouble() * 2_500
                        : slot + 400 + rng.nextDouble() * 2_000;
                if (at < nowMs + 50) {
                    // A slot already gone by when the start was seen: cross as soon as the car can
                    at = nowMs + 50 + rng.nextDouble() * 500;
                }
            } else {
                at = early
                        ? nowMs + 200 + rng.nextDouble() * 500
                        : nowMs + 1_500 + i * 600 + rng.nextDouble() * 800;
            }
            car.startAt(at);
        }
    }
}
