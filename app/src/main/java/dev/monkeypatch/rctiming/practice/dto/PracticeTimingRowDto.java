package dev.monkeypatch.rctiming.practice.dto;

/**
 * DTO representing a single racer's timing row in a practice session.
 * Used for live STOMP broadcasts and REST snapshot responses to officials.
 *
 * <p>The last three fields come from the transponder match (#1177) and are only set while the "Match practice drivers
 * from history" experiment is on: {@code matchNote} says where a name chosen from history came from (null for a name
 * from an entry or given by an official), {@code suggestionCount} is how many drivers' lists hold an unknown
 * car's number when more than one does (0 otherwise), and {@code notEntered} marks a car not on the entry list of
 * the session's event. None of them reaches the public practice board.
 */
public record PracticeTimingRowDto(
        int position,
        String transponderNumber,
        Long userId,
        String racerName,
        int laps,
        Long bestLapMs,
        Long bestConsecutiveNMs,
        Long lastLapMs,
        int runs,
        boolean isUnknown,
        String matchNote,
        int suggestionCount,
        boolean notEntered
) {
    /** A row with no match information, as before the match existed. */
    public PracticeTimingRowDto(int position, String transponderNumber, Long userId, String racerName, int laps,
                                Long bestLapMs, Long bestConsecutiveNMs, Long lastLapMs, int runs,
                                boolean isUnknown) {
        this(position, transponderNumber, userId, racerName, laps, bestLapMs, bestConsecutiveNMs, lastLapMs, runs,
                isUnknown, null, 0, false);
    }
}
