package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Writes a new run order for an event by giving every race a {@code run_rank} (see {@code RunOrderSort}), so race
 * control, the boards and the pre-race check all read the same order. Shared by {@link FinalsRunOrderService} and
 * {@link HeatRunOrderService}. Runs in the caller's transaction and thread.
 */
@Component
class RunRanker {

    private final RaceRepository raceRepository;

    RunRanker(RaceRepository raceRepository) {
        this.raceRepository = raceRepository;
    }

    /** Ranks the races 1, 2, 3… in the order given, saving only the ones whose rank changes. */
    void rank(List<Long> raceIdsInOrder) {
        for (int i = 0; i < raceIdsInOrder.size(); i++) {
            Race each = raceRepository.getOrThrow(raceIdsInOrder.get(i));
            if (!Objects.equals(each.getRunRank(), i + 1)) {
                each.setRunRank(i + 1);
                raceRepository.save(each);
            }
        }
    }
}
