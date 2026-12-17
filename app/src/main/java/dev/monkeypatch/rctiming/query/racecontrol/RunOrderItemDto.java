package dev.monkeypatch.rctiming.query.racecontrol;

import java.time.Instant;
import java.util.List;

/**
 * One race in an event's run order, as the race control left panel lists it ({@link RunOrderQuery}).
 *
 * @param sequenceInEvent the round's place in the event's run order
 * @param sequenceInRound the race's place within its round, which orders the heats of all classes in the round
 * @param startedAt       when the race started, or null until it has
 * @param finalsRound     which round of finals a final is, null when its class has one (#865)
 * @param classColour     the colour the club picked for the class as {@code #rrggbb}, or null for none (#482)
 * @param current         the race is on the grid or the track (called to the grid, running or stopped) (#967)
 * @param locked          an official locked the heat in the heat organiser (#1119)
 * @param next            the race to run next: the first pending race in the run order while no race is current, so
 *                        at most one item has it and none does while a race is current (#967)
 */
public record RunOrderItemDto(
        long raceId,
        long eventClassId,
        int sequenceInEvent,
        int roundNumber,
        String roundType,       // "PRACTICE" | "QUALIFIER" | "FINAL"
        String className,
        int heatNumber,
        String finalLetter,     // null for practice/qualifier
        String status,
        int sequenceInRound,
        Instant startedAt,  // null until race starts
        String classColour,
        Integer finalsRound,
        boolean current,
        boolean next,
        boolean locked
) {

    /** An item not yet marked current or next; {@link #marked} sets the marks for a whole run order. */
    public RunOrderItemDto(long raceId, long eventClassId, int sequenceInEvent, int roundNumber, String roundType,
                           String className, int heatNumber, String finalLetter, String status, int sequenceInRound,
                           Instant startedAt, String classColour, Integer finalsRound) {
        this(raceId, eventClassId, sequenceInEvent, roundNumber, roundType, className, heatNumber, finalLetter, status,
                sequenceInRound, startedAt, classColour, finalsRound, false, false, false);
    }

    /** An item not yet marked current or next, with its lock state. */
    public RunOrderItemDto(long raceId, long eventClassId, int sequenceInEvent, int roundNumber, String roundType,
                           String className, int heatNumber, String finalLetter, String status, int sequenceInRound,
                           Instant startedAt, String classColour, Integer finalsRound, boolean locked) {
        this(raceId, eventClassId, sequenceInEvent, roundNumber, roundType, className, heatNumber, finalLetter, status,
                sequenceInRound, startedAt, classColour, finalsRound, false, false, locked);
    }

    /**
     * The run order with {@code current} and {@code next} set, from the list's order and the races' statuses, so no
     * client has to work out which race is next. Order and everything else are kept.
     */
    public static List<RunOrderItemDto> marked(List<RunOrderItemDto> items) {
        boolean busy = items.stream().anyMatch(RunOrderItemDto::onGridOrTrack);
        Long nextId = busy ? null : items.stream().filter(i -> "PENDING".equals(i.status()))
                .map(RunOrderItemDto::raceId).findFirst().orElse(null);
        return items.stream().map(i -> new RunOrderItemDto(i.raceId, i.eventClassId, i.sequenceInEvent, i.roundNumber,
                i.roundType, i.className, i.heatNumber, i.finalLetter, i.status, i.sequenceInRound, i.startedAt,
                i.classColour, i.finalsRound, i.onGridOrTrack(), nextId != null && nextId == i.raceId, i.locked)).toList();
    }

    private boolean onGridOrTrack() {
        return "GRID".equals(status) || "RUNNING".equals(status) || "STOPPED".equals(status);
    }
}
