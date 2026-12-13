package dev.monkeypatch.rctiming.domain.racecontrol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Spots the laps of a finished heat where the decoder probably missed a crossing, and suggests where to split them
 * (#956). A missed crossing shows as one lap about twice as long as the car's usual lap, followed by a normal one.
 *
 * <p>A lap is a candidate when it is {@value #MIN_RATIO} to {@value #MAX_RATIO} times the car's own median lap. It is
 * not flagged when at least half of the other cars were also slow on the same lap, which is a crash or a caution and
 * not a missed crossing. A car with fewer than {@value #MIN_LAPS} timed laps has no median worth comparing with, so
 * none of its laps are flagged. The suggested split is the middle of the lap.
 *
 * <p>Pure: no Spring and no database, so the rule can be tested on its own. Called by {@code LapReviewQuery} on a
 * request thread.
 */
public final class LapSplitSuggester {

    /** A lap shorter than this many medians is not a missed crossing. */
    static final double MIN_RATIO = 1.75;
    /** A lap longer than this many medians is more than one missed crossing or a stop, and is left for the official. */
    static final double MAX_RATIO = 2.35;
    /** A lap this many medians long counts as slow for the "everyone was slow" check. */
    static final double SLOW_RATIO = 1.4;
    static final int MIN_LAPS = 3;

    private LapSplitSuggester() {}

    /** A timed lap: its number in the timed result and its time in milliseconds. */
    public record TimedLap(int lapNumber, long timeMs) {}

    /** A suggestion for one lap: the length of the first new lap and the car's median lap it was judged against. */
    public record Suggestion(long firstPartMs, long medianMs) {}

    /**
     * @param lapsByEntry each car's timed laps in lap order
     * @return for each car, the suggestion per lap number; cars and laps with none are left out
     */
    public static Map<Long, Map<Integer, Suggestion>> suggest(Map<Long, List<TimedLap>> lapsByEntry) {
        Map<Long, Long> medians = new HashMap<>();
        lapsByEntry.forEach((entryId, laps) -> {
            if (laps.size() >= MIN_LAPS) {
                medians.put(entryId, median(laps));
            }
        });

        Map<Long, Map<Integer, Suggestion>> result = new HashMap<>();
        lapsByEntry.forEach((entryId, laps) -> {
            Long median = medians.get(entryId);
            if (median == null) {
                return;
            }
            for (TimedLap lap : laps) {
                double ratio = (double) lap.timeMs() / median;
                if (ratio < MIN_RATIO || ratio > MAX_RATIO || everyoneSlow(entryId, lap.lapNumber(), lapsByEntry, medians)) {
                    continue;
                }
                result.computeIfAbsent(entryId, k -> new HashMap<>())
                        .put(lap.lapNumber(), new Suggestion(Math.max(1, lap.timeMs() / 2), median));
            }
        });
        return result;
    }

    /** Whether at least half of the other cars with a median were slow on that lap number (with at least two of them). */
    private static boolean everyoneSlow(long entryId, int lapNumber, Map<Long, List<TimedLap>> lapsByEntry,
                                        Map<Long, Long> medians) {
        int others = 0;
        int slow = 0;
        for (Map.Entry<Long, List<TimedLap>> other : lapsByEntry.entrySet()) {
            Long median = medians.get(other.getKey());
            if (other.getKey() == entryId || median == null) {
                continue;
            }
            for (TimedLap lap : other.getValue()) {
                if (lap.lapNumber() == lapNumber) {
                    others++;
                    if ((double) lap.timeMs() / median >= SLOW_RATIO) {
                        slow++;
                    }
                    break;
                }
            }
        }
        return others >= 2 && slow * 2 >= others;
    }

    /** A lap under this share of the car's median is a short-lap candidate (#1037). */
    static final double SHORT_RATIO = 0.75;
    /** A short lap and the lap after it must add up to between these shares of the median to look like one lap counted twice. */
    static final double COMBINED_MIN_RATIO = 0.75;
    static final double COMBINED_MAX_RATIO = 1.35;

    /** A short lap: the car's median lap and how long it and the next lap are together. */
    public record ShortLap(long medianMs, long combinedMs) {}

    /**
     * Spots laps much shorter than the car's usual lap that, with the lap after them, make one normal lap: a crossing
     * counted twice, such as a hand tap and the decoder (#1037). The lap and the one after it are both short; the
     * result names the first. Not flagged when at least half of the other cars (and two or more) were also short on
     * that lap number, or for a car with fewer than {@value #MIN_LAPS} laps. Pure.
     *
     * @return for each car, the short laps by lap number
     */
    public static Map<Long, Map<Integer, ShortLap>> suggestShort(Map<Long, List<TimedLap>> lapsByEntry) {
        Map<Long, Long> medians = new HashMap<>();
        lapsByEntry.forEach((entryId, laps) -> {
            if (laps.size() >= MIN_LAPS) {
                medians.put(entryId, median(laps));
            }
        });
        Map<Long, Map<Integer, ShortLap>> result = new HashMap<>();
        lapsByEntry.forEach((entryId, laps) -> {
            Long median = medians.get(entryId);
            if (median == null) {
                return;
            }
            for (int i = 0; i + 1 < laps.size(); i++) {
                TimedLap lap = laps.get(i);
                TimedLap next = laps.get(i + 1);
                long combined = lap.timeMs() + next.timeMs();
                if (next.lapNumber() == lap.lapNumber() + 1
                        && (double) lap.timeMs() / median < SHORT_RATIO
                        && combined >= COMBINED_MIN_RATIO * median && combined <= COMBINED_MAX_RATIO * median
                        && !everyoneShort(entryId, lap.lapNumber(), lapsByEntry, medians)) {
                    result.computeIfAbsent(entryId, k -> new HashMap<>())
                            .put(lap.lapNumber(), new ShortLap(median, combined));
                }
            }
        });
        return result;
    }

    /** Whether at least half of the other cars with a median (two or more) were also short on that lap number. */
    private static boolean everyoneShort(long entryId, int lapNumber, Map<Long, List<TimedLap>> lapsByEntry,
                                         Map<Long, Long> medians) {
        int others = 0;
        int quick = 0;
        for (Map.Entry<Long, List<TimedLap>> other : lapsByEntry.entrySet()) {
            Long median = medians.get(other.getKey());
            if (other.getKey() == entryId || median == null) {
                continue;
            }
            for (TimedLap lap : other.getValue()) {
                if (lap.lapNumber() == lapNumber) {
                    others++;
                    if ((double) lap.timeMs() / median < SHORT_RATIO) {
                        quick++;
                    }
                    break;
                }
            }
        }
        return others >= 2 && quick * 2 >= others;
    }

    private static long median(List<TimedLap> laps) {
        List<Long> times = new ArrayList<>(laps.size());
        laps.forEach(l -> times.add(l.timeMs()));
        Collections.sort(times);
        int mid = times.size() / 2;
        return times.size() % 2 == 1 ? times.get(mid) : (times.get(mid - 1) + times.get(mid)) / 2;
    }
}
