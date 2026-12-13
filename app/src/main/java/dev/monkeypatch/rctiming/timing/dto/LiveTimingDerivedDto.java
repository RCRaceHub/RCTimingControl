package dev.monkeypatch.rctiming.timing.dto;

/**
 * What the server works out for one car's live timing row from the row, the race clock and the club's thresholds, so
 * that no client has to repeat the rules or read a clock that matches the timing laptop's (#966). Sent inside
 * {@link LiveTimingRowDto#derived()} on {@code /topic/race/{raceId}/timing} and the boards' timing read.
 *
 * <p>The time-based values (pace, lap state, no signal, predicted laps) are null or false while the race clock is not
 * running, and for a car with no average lap yet or one that has taken the flag. The server sends a fresh row set when
 * one of them flips, about once a second at most, but never just because {@code lapElapsedMs} moved on.
 *
 * @param pace          {@code "on"} while the car's last lap was no slower than its average and the lap it is on has
 *                      not run late, {@code "off"} once either stops being true, null when there is no pace to judge
 * @param lapState      where the lap in progress is against the car's own average: {@code "under"} until the average,
 *                      {@code "at"} until the club's late margin past it, then {@code "late"}; null with no average
 * @param lapElapsedMs  how long the car has been on its current lap when the message was made, in milliseconds, counted
 *                      from the later of its last crossing and the last resume, so a stop is not held against it. A
 *                      client keeps its lap bar moving from this with its own timer, so it needs no clock offset;
 *                      null when {@code lapState} is
 * @param signalLost    the decoder has not seen the car for three of its average laps (at least 15 s)
 * @param predictedLaps the laps the car is on course to have when a timed race ends for it, null when unknown
 * @param placesGained  places gained since the start, negative for lost, null with no grid place; ranked among the
 *                      cars that have crossed the line, so it moves only at the line
 * @param close         the car is within the club's close gap of the car ahead on the same lap, after its first lap
 * @param closeGapMs    the gap to the car ahead where the car could count as close (not the leader, on the same lap,
 *                      not finished, a lap counted), else null; a board that sets its own close gap compares this
 *                      with it, so every board agrees on which cars may be close
 * @param windowEndsMs  in a stagger start, when this car's own window ends on the race clock, in milliseconds: its
 *                      start (its slot, or its first crossing if it was late) plus the race length; null for any
 *                      other start, a race with no length or a car with no slot (#1038); a car yet to cross shows its slot's end, which moves
 *                      if it starts late
 */
public record LiveTimingDerivedDto(
        String pace,
        String lapState,
        Long lapElapsedMs,
        boolean signalLost,
        Integer predictedLaps,
        Integer placesGained,
        boolean close,
        Long closeGapMs,
        Long windowEndsMs
) {

    /** The same values with the lap's elapsed time set to {@code null}, to tell whether anything but time moved on. */
    public LiveTimingDerivedDto withoutElapsed() {
        return new LiveTimingDerivedDto(pace, lapState, null, signalLost, predictedLaps, placesGained, close,
                closeGapMs, windowEndsMs);
    }
}
