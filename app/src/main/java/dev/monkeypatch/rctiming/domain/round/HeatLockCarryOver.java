package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Keeps the heat organiser's locks (#1119) across a regenerated run order. Regenerating throws every round, heat and
 * grid away and deals them again, so a lock stored on the old rows would vanish. The caller {@link #capture}s the
 * locks first and {@link #restore}s them once the new heats exist, in the same transaction: a locked driver goes back
 * into the heat (and grid place) they held, and a locked heat gets all its drivers back and is locked again.
 *
 * <p>Heats are matched by round type and number, class and heat number. A lock whose heat no longer exists, or whose
 * driver is no longer in the class's heats of that round (withdrawn), is dropped and counted, so the official can be
 * told. A move that would leave a heat empty swaps the driver with an unpinned one instead. Runs on a request thread
 * inside the caller's write transaction; it writes no audit row of its own, the caller records the counts.
 */
@Service
@Transactional
public class HeatLockCarryOver {

    private final RoundRepository roundRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository raceEntryRepository;

    public HeatLockCarryOver(RoundRepository roundRepository, RaceRepository raceRepository,
                             RaceEntryRepository raceEntryRepository) {
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.raceEntryRepository = raceEntryRepository;
    }

    /** Which heat: the same key in the old and the new run order. */
    record HeatKey(String roundType, int roundNumber, Long eventClassId, int heatNumber) {}

    /** A driver's place in a locked heat, and whether the driver is locked themselves. */
    record Held(Long entryId, Integer gridPosition, boolean locked) {}

    /** The drivers of a heat holding a lock, in grid order, and whether the heat itself is locked. */
    record HeldHeat(boolean locked, List<Held> drivers) {}

    /** The locks of a run order about to be replaced; see {@link #capture}. */
    public record Locks(Map<HeatKey, HeldHeat> heats) {
        /** Whether there is anything to carry over. */
        public boolean isEmpty() {
            return heats.isEmpty();
        }
    }

    /** What {@link #restore} did: locks put back, and locks dropped because their heat or driver is gone. */
    public record Restored(int kept, int dropped) {}

    /** The locks on the event's heats, with the drivers of every heat that has one, in grid order. */
    public Locks capture(Long eventId) {
        Map<HeatKey, HeldHeat> held = new LinkedHashMap<>();
        for (Round round : roundRepository.findByEventIdOrderBySequenceInEvent(eventId)) {
            for (Race race : raceRepository.findByRoundIdOrderBySequenceInRound(round.getId())) {
                if (race.getFinalLetter() != null) {
                    continue;
                }
                List<RaceEntry> rows = raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId());
                if (race.isLocked() || rows.stream().anyMatch(RaceEntry::isLocked)) {
                    held.put(key(round, race), new HeldHeat(race.isLocked(), rows.stream()
                            .map(r -> new Held(r.getEntryId(), r.getGridPosition(), r.isLocked())).toList()));
                }
            }
        }
        return new Locks(held);
    }

    /**
     * Puts the captured locks onto the event's new heats. A locked heat takes back every driver it held, in their old
     * places; a locked driver takes back their own place only. Other drivers fill the places that are left in the
     * order the new deal gave them, and every heat touched is renumbered 1 to N with car numbers following.
     */
    public Restored restore(Long eventId, Locks locks) {
        if (locks.isEmpty()) {
            return new Restored(0, 0);
        }
        int kept = 0;
        int dropped = 0;
        Set<HeatKey> matched = new LinkedHashSet<>();
        for (Round round : roundRepository.findByEventIdOrderBySequenceInEvent(eventId)) {
            List<Race> heats = raceRepository.findByRoundIdOrderBySequenceInRound(round.getId()).stream()
                    .filter(r -> r.getFinalLetter() == null).toList();
            Set<Race> touched = new LinkedHashSet<>();
            Map<Race, List<Held>> pinned = new LinkedHashMap<>();
            for (Race target : heats) {
                HeldHeat held = locks.heats().get(key(round, target));
                if (held == null) {
                    continue;
                }
                matched.add(key(round, target));
                Set<Long> keep = new LinkedHashSet<>();
                for (Held driver : held.drivers()) {
                    if (held.locked() || driver.locked()) {
                        keep.add(driver.entryId());
                    }
                }
                for (Held driver : held.drivers()) {
                    if (!keep.contains(driver.entryId())) {
                        continue;
                    }
                    if (pin(heats, target, driver, keep, touched)) {
                        pinned.computeIfAbsent(target, k -> new ArrayList<>()).add(driver);
                        kept++;
                    } else {
                        dropped++;
                    }
                }
                if (held.locked()) {
                    target.setLocked(true);
                    raceRepository.save(target);
                }
                touched.add(target);
            }
            for (Race heat : touched) {
                arrange(heat, pinned.getOrDefault(heat, List.of()), locks.heats().get(key(round, heat)));
            }
        }
        for (Map.Entry<HeatKey, HeldHeat> gone : locks.heats().entrySet()) {
            if (!matched.contains(gone.getKey())) {
                dropped += (int) gone.getValue().drivers().stream()
                        .filter(d -> gone.getValue().locked() || d.locked()).count();
            }
        }
        return new Restored(kept, dropped);
    }

    /**
     * Makes sure the driver is in {@code target}, moving their row from the other heat of the same class in this
     * round that the new deal put them in. When leaving would empty that heat, a driver of the target who is not
     * pinned there swaps places with them instead, so no heat is left empty. False when they are in no heat of the
     * class, or there is nobody to swap.
     */
    private boolean pin(List<Race> heats, Race target, Held driver, Set<Long> keep, Set<Race> touched) {
        for (Race from : heats) {
            if (!Objects.equals(from.getEventClassId(), target.getEventClassId())) {
                continue;
            }
            var row = raceEntryRepository.findByRaceIdAndEntryId(from.getId(), driver.entryId());
            if (row.isEmpty()) {
                continue;
            }
            if (!from.getId().equals(target.getId())) {
                if (raceEntryRepository.findByRaceIdOrderByGridPosition(from.getId()).size() < 2) {
                    RaceEntry swap = raceEntryRepository.findByRaceIdOrderByGridPosition(target.getId()).stream()
                            .filter(r -> !keep.contains(r.getEntryId())).findFirst().orElse(null);
                    if (swap == null) {
                        return false;
                    }
                    swap.setRaceId(from.getId());
                    swap.setGridPosition(null);
                    raceEntryRepository.save(swap);
                }
                RaceEntry moving = row.get();
                moving.setRaceId(target.getId());
                moving.setGridPosition(null);
                raceEntryRepository.save(moving);
                touched.add(from);
            }
            return true;
        }
        return false;
    }

    /**
     * Orders the heat so each pinned driver is on the grid place they held (or the nearest free one), the others fill
     * the rest in their present order, and restores the pinned drivers' own locks. Grid places are written only for
     * a heat that had them; car numbers always follow the new order.
     */
    private void arrange(Race heat, List<Held> pinned, HeldHeat held) {
        List<RaceEntry> rows = new ArrayList<>(raceEntryRepository.findByRaceIdOrderByGridPosition(heat.getId()));
        boolean grid = rows.stream().anyMatch(r -> r.getGridPosition() != null)
                || (held != null && held.drivers().stream().anyMatch(d -> d.gridPosition() != null));
        RaceEntry[] slots = new RaceEntry[rows.size()];
        List<Held> byPlace = new ArrayList<>(pinned);
        byPlace.sort(Comparator.comparing(h -> h.gridPosition() == null ? Integer.MAX_VALUE : h.gridPosition()));
        Set<Long> placed = new LinkedHashSet<>();
        for (Held h : byPlace) {
            RaceEntry row = rows.stream().filter(r -> r.getEntryId().equals(h.entryId())).findFirst().orElse(null);
            if (row == null || h.gridPosition() == null) {
                continue;
            }
            int index = Math.min(h.gridPosition(), slots.length) - 1;
            while (index < slots.length && slots[index] != null) {
                index++;
            }
            for (int i = Math.min(h.gridPosition(), slots.length) - 1; index >= slots.length && i >= 0; i--) {
                if (slots[i] == null) {
                    index = i;
                }
            }
            slots[index] = row;
            placed.add(h.entryId());
        }
        int next = 0;
        for (RaceEntry row : rows) {
            if (placed.contains(row.getEntryId())) {
                continue;
            }
            while (slots[next] != null) {
                next++;
            }
            slots[next] = row;
        }
        Set<Long> lockedDrivers = new LinkedHashSet<>();
        pinned.stream().filter(Held::locked).forEach(h -> lockedDrivers.add(h.entryId()));
        for (int i = 0; i < slots.length; i++) {
            slots[i].setGridPosition(grid ? i + 1 : null);
            slots[i].setCarNumber(i + 1);
            slots[i].setLocked(lockedDrivers.contains(slots[i].getEntryId()));
            raceEntryRepository.save(slots[i]);
        }
    }

    private static HeatKey key(Round round, Race race) {
        return new HeatKey(round.getType().name(), round.getRoundNumber(), race.getEventClassId(),
                race.getHeatNumber());
    }
}
