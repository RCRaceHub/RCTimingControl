package dev.monkeypatch.rctiming.query.prediction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Projects where each driver of a class is heading from the low-points qualifying so far: the qualifying rank they
 * hold, the best and worst rank the rounds still to run could leave them in, the final that leads to and the event
 * place it gives. Pure and Spring-free; the read service feeds it the current order and the finals layout.
 *
 * <p>The event place assumes every driver finishes where they start: the grid places run A, then B, and so on, so a
 * driver's event place is their qualifying rank. Once finals run, real results replace it.
 *
 * <p>The rank bounds are safe but loose: a driver cannot rank better than the number of rivals who are certainly
 * ahead even at their best, and cannot rank worse than the rivals who are certainly behind even at their worst. They
 * ignore that two drivers cannot both take 1st in a round, and treat a tie on points as possible either way, since
 * laps then decide it.
 */
public final class PlacePredictor {

    private PlacePredictor() {}

    /**
     * A driver's rounds so far.
     *
     * @param entryId     the entry
     * @param roundPlaces their place (their points) in each round scored, one value per round; a round they missed
     *                    holds the penalty place the scoring gave them
     */
    public record Driver(long entryId, List<Integer> roundPlaces) {}

    /**
     * What a driver is heading for.
     *
     * @param entryId        the entry
     * @param rank           the qualifying rank now (1 is best), which is also the projected event place
     * @param bestRank       the best rank the rounds still to run could give
     * @param worstRank      the worst rank they could give
     * @param projectedFinal letter of the final the current rank leads to
     * @param bestFinal      letter of the best final still possible
     * @param worstFinal     letter of the worst final still possible
     * @param locked         true when the final is settled: best and worst possible rank are in the same final
     * @param canBump        true when the driver sits in a lower final's bump places, so a win there could lift them
     *                       into the final above
     */
    public record Prediction(long entryId, int rank, int bestRank, int worstRank, String projectedFinal,
                             String bestFinal, String worstFinal, boolean locked, boolean canBump) {}

    /**
     * @param ordered        the drivers in current qualifying order, best first
     * @param roundsToRun    rounds not yet scored, at least 0
     * @param bestX          rounds that count (the format's best heats count), 0 for every round
     * @param plan           the finals layout for this field, or null when the class has no finals, in which case
     *                       the qualifying order is the event result and the final letters are empty
     */
    public static List<Prediction> predict(List<Driver> ordered, int roundsToRun, int bestX, FinalsPlan plan) {
        int field = ordered.size();
        int[] best = new int[field];
        int[] worst = new int[field];
        for (int i = 0; i < field; i++) {
            best[i] = total(ordered.get(i).roundPlaces(), roundsToRun, 1, bestX);
            worst[i] = total(ordered.get(i).roundPlaces(), roundsToRun, field, bestX);
        }
        List<Prediction> out = new ArrayList<>(field);
        for (int i = 0; i < field; i++) {
            int ahead = 0;
            int behind = 0;
            for (int j = 0; j < field; j++) {
                if (j == i) {
                    continue;
                }
                if (worst[j] < best[i]) {
                    ahead++;
                }
                if (best[j] > worst[i]) {
                    behind++;
                }
            }
            int rank = i + 1;
            int bestRank = Math.min(rank, 1 + ahead);
            int worstRank = Math.max(rank, field - behind);
            if (plan == null) {
                out.add(new Prediction(ordered.get(i).entryId(), rank, bestRank, worstRank, "", "", "",
                        bestRank == worstRank, false));
                continue;
            }
            FinalsPlan.Block now = plan.blockOf(rank);
            FinalsPlan.Block top = plan.blockOf(bestRank);
            FinalsPlan.Block bottom = plan.blockOf(worstRank);
            // A win in a final can lift a driver into the final above only when that final has bump places
            int at = plan.blocks().indexOf(now);
            boolean canBump = at > 0 && plan.blocks().get(at - 1).bumpPlaces() > 0;
            out.add(new Prediction(ordered.get(i).entryId(), rank, bestRank, worstRank, now.letter(), top.letter(),
                    bottom.letter(), top.letter().equals(bottom.letter()), canBump));
        }
        out.sort(Comparator.comparingInt(Prediction::rank));
        return out;
    }

    /**
     * The low-points total of the best {@code bestX} rounds once {@code toRun} more rounds each score
     * {@code place}.
     */
    private static int total(List<Integer> done, int toRun, int place, int bestX) {
        List<Integer> all = new ArrayList<>(done);
        for (int i = 0; i < toRun; i++) {
            all.add(place);
        }
        all.sort(Comparator.naturalOrder());
        int counted = bestX <= 0 ? all.size() : Math.min(bestX, all.size());
        int sum = 0;
        for (int i = 0; i < counted; i++) {
            sum += all.get(i);
        }
        return sum;
    }
}
