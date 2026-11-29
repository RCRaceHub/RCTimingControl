package dev.monkeypatch.rctiming.domain.dayplan;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides in what order the heats of several class groups run inside one round of a span (#872). Pure, so the
 * generator, the generate review and the estimator share one answer.
 *
 * <p>Sequential runs one group's heats after the other's. Interlaced spreads each group's heats evenly through the
 * round: at every step the next heat comes from the group that is furthest behind its fair share, the earlier group
 * winning a tie. Three heats of group 1 and one of group 2 run as G1, G1, G2, G1, so the group with fewer heats is
 * not left waiting until the end.
 */
public final class HeatOrdering {

    private HeatOrdering() {
    }

    /** One heat in the order: the 0-based group and the 1-based heat number within that group. */
    public record Slot(int group, int heat) {}

    /**
     * The running order for groups holding the given numbers of heats.
     *
     * @param heatsPerGroup the heats each group has in this round, in group order
     * @param interlaced    true to spread the groups through the round, false to run them one after the other
     * @return every heat once, first to run first
     */
    public static List<Slot> order(List<Integer> heatsPerGroup, boolean interlaced) {
        List<Slot> order = new ArrayList<>();
        if (!interlaced) {
            for (int g = 0; g < heatsPerGroup.size(); g++) {
                for (int h = 1; h <= heatsPerGroup.get(g); h++) {
                    order.add(new Slot(g, h));
                }
            }
            return order;
        }
        int[] placed = new int[heatsPerGroup.size()];
        int total = heatsPerGroup.stream().mapToInt(Integer::intValue).sum();
        for (int n = 0; n < total; n++) {
            int best = -1;
            double bestShare = Double.MAX_VALUE;
            for (int g = 0; g < placed.length; g++) {
                int heats = heatsPerGroup.get(g);
                if (placed[g] >= heats) {
                    continue;
                }
                double share = (placed[g] + 0.5) / heats;
                if (share < bestShare) {
                    bestShare = share;
                    best = g;
                }
            }
            order.add(new Slot(best, ++placed[best]));
        }
        return order;
    }
}
