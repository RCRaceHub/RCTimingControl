package dev.monkeypatch.rctiming.query.racecontrol;

import java.util.List;

/**
 * The combined result of a class that runs its finals in rounds (#865). Each round places the whole class (the A
 * final's order, then the drivers left in the B, and so on); a driver's place is their points and the lowest total
 * over the counting rounds wins.
 *
 * @param eventClassId   the class
 * @param className      the racing class's name
 * @param rounds         how many rounds of finals the class has
 * @param roundsCounted  how many of a driver's rounds count, 0 for all of them
 * @param scoredRounds   the numbers of the rounds in the table: those finished with no final abandoned
 * @param complete       whether every final of every round has finished; until then the order is provisional
 * @param rows           the drivers best first, empty until a round is scored; {@code legPoints} and
 *                       {@code counted} hold one value for each of {@code scoredRounds}
 */
public record FinalsRoundsDto(Long eventClassId, String className, int rounds, int roundsCounted,
                              List<Integer> scoredRounds, boolean complete, List<FinalLegsDto.Row> rows) {}
