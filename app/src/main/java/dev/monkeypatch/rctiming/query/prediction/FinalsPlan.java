package dev.monkeypatch.rctiming.query.prediction;

import dev.monkeypatch.rctiming.domain.round.BumpUpSeedingService;

import java.util.ArrayList;
import java.util.List;

/**
 * Which qualifying ranks go to which final, worked out the way {@code BumpUpSeedingService.seedFinals} fills the
 * grids: from the top final down, each taking its regular places, with the lowest final (which runs first) taking
 * whoever is left so it is always the smallest. Pure arithmetic, no database; used by {@link PlacePredictor} to say
 * which final a projected rank leads to.
 *
 * @param blocks the finals from the top (A) down, each with the ranks it takes; finals the field is too small to fill
 *               are not listed, as {@code seedFinals} drops them
 */
public record FinalsPlan(List<Block> blocks) {

    /**
     * One final's share of the qualifying order.
     *
     * @param letter     the final's letter, "A" for the top
     * @param firstRank  the best qualifying rank (1 is best) in the final
     * @param lastRank   the worst qualifying rank in the final
     * @param bumpPlaces places at the back of the grid that the final below can win by bumping up; the drivers who
     *                   take them are not among the ranks above
     */
    public record Block(String letter, int firstRank, int lastRank, int bumpPlaces) {}

    /**
     * Splits a field over the finals.
     *
     * @param field        number of ranked drivers, at least 0
     * @param finalsCount  finals the class has, at least 1
     * @param carsPerFinal cars on a final's grid, as chosen by {@code AutoFinalsSeedingService.layout}
     * @param bumpCount    bump places per final above the lowest, 0 for none
     * @param fillTopFirst true for a Points Finals format that fills every final above the lowest to its full grid,
     *                     with no bumping and no unused finals dropped
     */
    public static FinalsPlan of(int field, int finalsCount, int carsPerFinal, int bumpCount, boolean fillTopFirst) {
        int bump = fillTopFirst ? 0 : bumpCount;
        int used = Math.max(1, finalsCount);
        if (!fillTopFirst) {
            used = Math.min(used, BumpUpSeedingService.finalsNeeded(field, carsPerFinal, bump));
        }
        List<Block> blocks = new ArrayList<>();
        int next = 0;
        for (int f = 0; f < used; f++) {
            int remaining = field - next;
            boolean lowest = f == used - 1;
            int take = lowest ? remaining : Math.min(carsPerFinal - bump, remaining);
            take = Math.max(0, take);
            blocks.add(new Block(String.valueOf((char) ('A' + f)), next + 1, next + take, lowest ? 0 : bump));
            next += take;
        }
        return new FinalsPlan(List.copyOf(blocks));
    }

    /** The block a qualifying rank (1 is best) falls in; the lowest block for a rank beyond the field. */
    public Block blockOf(int rank) {
        for (Block block : blocks) {
            if (rank <= block.lastRank()) {
                return block;
            }
        }
        return blocks.get(blocks.size() - 1);
    }
}
