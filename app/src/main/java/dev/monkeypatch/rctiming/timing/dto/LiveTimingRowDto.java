package dev.monkeypatch.rctiming.timing.dto;

/**
 * One car's line in a live timing update, broadcast on {@code /topic/race/{raceId}/timing} and sent to the
 * boards. Times are in milliseconds. {@code lastPassingTimeMs} is a wall-clock time (UTC milliseconds), not a lap
 * time. {@code carNumber} is the entry's car number for this race, null when none was recorded.
 * The gap fields are null where no time gap means anything: for the leader, and for a car on a different lap
 * from the one it is measured against, which shows as {@code lapsDown} or {@code intervalLapsDown} instead.
 * {@code totalTimeMs} is the time from the race's start (a rolling start's first crossing) to the car's last
 * crossing plus its time penalties, the same figure the result keeps once the race finishes; in a stagger start it runs
 * from the car's own first counted crossing instead, and is null until the car has completed a lap. It is also null
 * before the car has crossed or when the start is not known. {@code timePenaltyMs} is the time the referee has added so far, 0 for none;
 * the order, the gaps and {@code totalTimeMs} already include it. {@code startPosition} is the car's 1-based place on
 * the race's grid, null when it had none; the boards compare it with {@code position} for a places-gained arrow (#479).
 * {@code flyingLap} is true while the car's latest lap is a flying lap (it beat the average of the laps before it, with
 * at least three to beat, the first lap left out), so the boards show a flame until the car's next lap.
 * {@code derived} holds the values worked out from the row and the race clock on the server (#966): pace, no signal,
 * predicted laps, places gained, the close flag and the lap's elapsed time. Null on rows that did not come from live
 * timing (a stored result). Where it is set, {@code lapsDown} and {@code intervalLapsDown} are already held at 0 until
 * every car has crossed the line once. {@code handLap} is true while the car's latest lap was counted by hand (a hand
 * tap, or the lap timed from one), so race control tags it until the car's next lap (#1037). It rides on the same row
 * as the public data API and the boards, which do not show it. A tap made before the race start is known adds no lap
 * time, so it is not tagged.
 */
public record LiveTimingRowDto(
        long entryId,
        String driverName,
        String carNumber,
        int position,
        int lapsCompleted,
        long lastPassingTimeMs,
        Long lastLapMs,
        Long bestLapMs,
        Long avgLapMs,
        Long overallFastestLapMs,
        int lapsDown,
        int intervalLapsDown,
        Long gapToLeaderMs,
        Long gapToAheadMs,
        Long totalTimeMs,
        /** The car has taken the flag: its time on the track is up and its last lap has counted. */
        boolean finished,
        long timePenaltyMs,
        Integer startPosition,
        boolean flyingLap,
        LiveTimingDerivedDto derived,
        boolean handLap
) {

    /** A row whose latest lap was not counted by hand. */
    public LiveTimingRowDto(long entryId, String driverName, String carNumber, int position, int lapsCompleted,
                            long lastPassingTimeMs, Long lastLapMs, Long bestLapMs, Long avgLapMs,
                            Long overallFastestLapMs, int lapsDown, int intervalLapsDown, Long gapToLeaderMs,
                            Long gapToAheadMs, Long totalTimeMs, boolean finished, long timePenaltyMs,
                            Integer startPosition, boolean flyingLap, LiveTimingDerivedDto derived) {
        this(entryId, driverName, carNumber, position, lapsCompleted, lastPassingTimeMs, lastLapMs, bestLapMs,
                avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs, gapToAheadMs,
                totalTimeMs, finished, timePenaltyMs, startPosition, flyingLap, derived, false);
    }

    /** A row with no derived values yet. */
    public LiveTimingRowDto(long entryId, String driverName, String carNumber, int position, int lapsCompleted,
                            long lastPassingTimeMs, Long lastLapMs, Long bestLapMs, Long avgLapMs,
                            Long overallFastestLapMs, int lapsDown, int intervalLapsDown, Long gapToLeaderMs,
                            Long gapToAheadMs, Long totalTimeMs, boolean finished, long timePenaltyMs,
                            Integer startPosition, boolean flyingLap) {
        this(entryId, driverName, carNumber, position, lapsCompleted, lastPassingTimeMs, lastLapMs, bestLapMs,
                avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs, gapToAheadMs,
                totalTimeMs, finished, timePenaltyMs, startPosition, flyingLap, null);
    }

    /** The same row with its derived values, and with the laps-down counts the server shows (see class comment). */
    public LiveTimingRowDto withDerived(LiveTimingDerivedDto derived, int lapsDown, int intervalLapsDown) {
        return new LiveTimingRowDto(entryId, driverName, carNumber, position, lapsCompleted, lastPassingTimeMs,
                lastLapMs, bestLapMs, avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs,
                gapToAheadMs, totalTimeMs, finished, timePenaltyMs, startPosition, flyingLap, derived, handLap);
    }

    /** A row whose latest lap is not a flying lap. */
    public LiveTimingRowDto(long entryId, String driverName, String carNumber, int position, int lapsCompleted,
                            long lastPassingTimeMs, Long lastLapMs, Long bestLapMs, Long avgLapMs,
                            Long overallFastestLapMs, int lapsDown, int intervalLapsDown, Long gapToLeaderMs,
                            Long gapToAheadMs, Long totalTimeMs, boolean finished, long timePenaltyMs,
                            Integer startPosition) {
        this(entryId, driverName, carNumber, position, lapsCompleted, lastPassingTimeMs, lastLapMs, bestLapMs,
                avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs, gapToAheadMs,
                totalTimeMs, finished, timePenaltyMs, startPosition, false);
    }

    /** A row with no grid position. */
    public LiveTimingRowDto(long entryId, String driverName, String carNumber, int position, int lapsCompleted,
                            long lastPassingTimeMs, Long lastLapMs, Long bestLapMs, Long avgLapMs,
                            Long overallFastestLapMs, int lapsDown, int intervalLapsDown, Long gapToLeaderMs,
                            Long gapToAheadMs, Long totalTimeMs, boolean finished, long timePenaltyMs) {
        this(entryId, driverName, carNumber, position, lapsCompleted, lastPassingTimeMs, lastLapMs, bestLapMs,
                avgLapMs, overallFastestLapMs, lapsDown, intervalLapsDown, gapToLeaderMs, gapToAheadMs,
                totalTimeMs, finished, timePenaltyMs, null, false);
    }
}
