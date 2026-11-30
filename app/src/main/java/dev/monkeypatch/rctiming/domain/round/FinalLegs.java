package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.RoundType;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Helpers for a final run in several legs, as the BRCA A final is (#427). The legs are races of one final's round:
 * leg 1 has heat number 1, the others 2, 3 and so on, and all carry the final's letter. Leg 1 is "the final" for
 * everything that lays out or edits finals (seeding, the line-up panel); the later legs only copy its grid. The same
 * copying keeps the later rounds of finals (#865) in step with the first.
 *
 * <p>Static and Spring-free so the seeding and line-up services can call it without taking another dependency. The
 * caller owns the transaction.
 */
final class FinalLegs {

    private FinalLegs() {
    }

    /** Whether the race is leg 2 or later of a final, which carries no line-up of its own. */
    static boolean isExtraLeg(Race race) {
        return race.getFinalLetter() != null && race.getHeatNumber() > 1;
    }

    /**
     * Copies each final's first round grid onto the same final of the later rounds of finals that has not been
     * called yet (#865). Does nothing for a class with a single round.
     */
    private static void copyToLaterRounds(RaceEntryRepository raceEntryRepository, List<Race> finals) {
        for (Race first : finals) {
            if (!Integer.valueOf(1).equals(first.getFinalsRound()) || first.getHeatNumber() != 1) {
                continue;
            }
            for (Race later : finals) {
                if (later.getFinalsRound() != null && later.getFinalsRound() > 1 && later.getHeatNumber() == 1
                        && later.getStatus() == RaceStatus.PENDING
                        && Objects.equals(later.getFinalLetter(), first.getFinalLetter())) {
                    // Anyone bumped up (left by a restarted final) moved up in round 1 only
                    copyGrid(raceEntryRepository, first, later, entry -> !entry.isBumped());
                }
            }
        }
    }

    /**
     * Copies each final's leg 1 grid onto its later legs that have not been called yet, so a seed or an edit of the
     * line-up reaches every leg. Each final's first round is also copied to its later rounds of finals first. Races
     * already called or started are left alone.
     */
    static void syncGrids(RaceRepository raceRepository, RaceEntryRepository raceEntryRepository, Long eventClassId) {
        List<Race> finals = raceRepository.findByEventClassIdAndRoundType(eventClassId, RoundType.FINAL);
        copyToLaterRounds(raceEntryRepository, finals);
        copyToLaterLegs(raceRepository, raceEntryRepository, eventClassId);
    }

    /**
     * Copies each final's leg 1 grid onto its later legs that have not been called yet, and nothing else. Used after
     * bump-ups, which must not overwrite the bump-ups already made in another round of finals.
     */
    static void copyToLaterLegs(RaceRepository raceRepository, RaceEntryRepository raceEntryRepository,
                                Long eventClassId) {
        List<Race> finals = raceRepository.findByEventClassIdAndRoundType(eventClassId, RoundType.FINAL);
        for (Race first : finals) {
            if (first.getFinalLetter() == null || first.getHeatNumber() != 1) {
                continue;
            }
            for (Race leg : finals) {
                boolean laterLeg = isExtraLeg(leg) && leg.getRoundId().equals(first.getRoundId())
                        && Objects.equals(leg.getFinalLetter(), first.getFinalLetter());
                if (!laterLeg || leg.getStatus() != RaceStatus.PENDING) {
                    continue;
                }
                copyGrid(raceEntryRepository, first, leg, entry -> true);
            }
        }
    }

    /** Replaces the target race's grid with a copy of the entries of the source race's grid that are included. */
    private static void copyGrid(RaceEntryRepository raceEntryRepository, Race from, Race to,
                                 Predicate<RaceEntry> included) {
        raceEntryRepository.deleteAll(raceEntryRepository.findByRaceIdOrderByGridPosition(to.getId()));
        for (RaceEntry source : raceEntryRepository.findByRaceIdOrderByGridPosition(from.getId()).stream()
                .filter(included).toList()) {
            RaceEntry copy = new RaceEntry();
            copy.setRaceId(to.getId());
            copy.setEntryId(source.getEntryId());
            copy.setGridPosition(source.getGridPosition());
            copy.setCarNumber(source.getCarNumber());
            copy.setBumped(source.isBumped());
            raceEntryRepository.save(copy);
        }
    }
}
