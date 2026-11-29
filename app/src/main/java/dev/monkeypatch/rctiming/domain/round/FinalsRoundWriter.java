package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.FinalLegsScope;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.ShikabaneConfig;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundStatus;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.round.dto.RoundGenerationRequest.ClassFinalsConfig;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Writes the empty finals of an event: one round per final of each class, with its races and no grid. Shared by
 * {@link RoundGeneratorService} (the whole run order) and {@link PlannedRoundGenerator} (a finals span of the day
 * plan), so both lay finals out the same way. {@link BumpUpSeedingService} fills the grids once qualifying is over.
 * It runs inside the caller's write transaction and on the caller's thread.
 */
@Component
class FinalsRoundWriter {

    private final RoundRepository roundRepository;
    private final RaceRepository raceRepository;
    private final EventClassRepository eventClassRepository;
    private final RaceFormatService raceFormatService;
    private final EventRepository eventRepository;

    FinalsRoundWriter(RoundRepository roundRepository, RaceRepository raceRepository,
                      EventClassRepository eventClassRepository, RaceFormatService raceFormatService,
                      EventRepository eventRepository) {
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.eventClassRepository = eventClassRepository;
        this.raceFormatService = raceFormatService;
        this.eventRepository = eventRepository;
    }

    /**
     * Writes the finals of {@code eventClasses}, lowest final first, every class running a round of finals before
     * any class starts its next (#865).
     *
     * @param classFinalsConfigs per-class finals counts that override the class's own, or none
     * @param daySpanId          the finals span of the day plan the rounds belong to, or null for the old generator
     * @param sequenceStart      the first free sequence number in the event
     * @return the next free sequence number in the event
     */
    int write(Long eventId, List<EventClass> eventClasses, List<ClassFinalsConfig> classFinalsConfigs,
              Long daySpanId, int sequenceStart) {
        List<SpanWindow> spans = daySpanId == null ? List.of() : List.of(new SpanWindow(daySpanId, Long.MAX_VALUE, 0));
        return write(eventId, eventClasses, classFinalsConfigs, spans, sequenceStart);
    }

    /**
     * One finals span's room for races: its id, its length and the gap left between races, in milliseconds. A class
     * whose finals are planned in several spans (they start on one day and finish on the next) runs as one
     * continuous set of finals; its rounds fill the first span until its length is used and carry on in the next.
     */
    record SpanWindow(Long spanId, long budgetMs, long gapMs) {}

    /**
     * As {@link #write(Long, List, List, Long, int)}, with the finals of {@code eventClasses} spread over
     * {@code spans} in order: each round goes to the first span with room left for it, the last span taking
     * whatever is left. An empty list leaves the rounds with no span, as the old generator does.
     */
    int write(Long eventId, List<EventClass> eventClasses, List<ClassFinalsConfig> classFinalsConfigs,
              List<SpanWindow> spans, int sequenceStart) {
        return new Run(eventId, eventClasses, classFinalsConfigs, spans).persist(sequenceStart);
    }

    /** One call's inputs, shared by the methods that write the finals. */
    private class Run {
        private final Long eventId;
        private final List<EventClass> eventClasses;
        private final List<ClassFinalsConfig> classFinalsConfigs;
        private final List<SpanWindow> spans;
        /** The span the next round goes to and the time of it already given out. */
        private int spanIndex;
        private long usedMs;

        Run(Long eventId, List<EventClass> eventClasses, List<ClassFinalsConfig> classFinalsConfigs,
            List<SpanWindow> spans) {
            this.eventId = eventId;
            this.eventClasses = eventClasses;
            this.classFinalsConfigs = classFinalsConfigs;
            this.spans = spans;
        }

        /** The span for a final of {@code legs} races, moving on to the next span once this one is full. */
        private Long spanFor(EventClass ec, int legs) {
            if (spans.isEmpty()) {
                return null;
            }
            Long duration = raceFormatService.raceDurationMs(ec, RoundType.FINAL);
            long cost = legs * ((duration == null ? 0 : duration) + spans.get(spanIndex).gapMs());
            if (usedMs > 0 && spanIndex < spans.size() - 1 && usedMs + cost > spans.get(spanIndex).budgetMs()) {
                spanIndex++;
                usedMs = 0;
            }
            usedMs += cost;
            return spans.get(spanIndex).spanId();
        }

        int persist(int sequenceStart) {
            // One round per final. Finals run lowest first (C, then B, then A), the bump-ups from each going
            // into the next. The rounds are made in reverse letter order so the lowest final gets the earliest
            // sequenceInEvent; the round number still follows the letter (A is 1).
            FinalLegsScope legsScope = eventRepository.findById(eventId)
                    .map(Event::getFinalLegsScope).orElse(FinalLegsScope.A_ONLY);
            // Every class runs a round of finals before any class starts its next one (#865)
            int mostRounds = eventClasses.stream().mapToInt(this::finalsRounds).max().orElse(1);
            for (int finalsRound = 1; finalsRound <= mostRounds; finalsRound++) {
                sequenceStart = persistFinalsRound(finalsRound, legsScope, sequenceStart);
            }
            return sequenceStart;
        }

        private int finalsRounds(EventClass ec) {
            return Math.max(1, raceFormatService.finalsRounds(ec));
        }

        /** The finals of every class that has this round of finals; returns the next free sequence in the event. */
        private int persistFinalsRound(int finalsRound, FinalLegsScope legsScope, int sequenceStart) {
            for (EventClass ec : eventClasses) {
                int rounds = finalsRounds(ec);
                if (finalsRound > rounds) {
                    continue;
                }
                Integer marker = rounds > 1 ? finalsRound : null;
                int finalsCount = resolveFinalsCount(ec);
                // Remembered so a later finals calculation can put back a final it dropped as unused
                if (!Integer.valueOf(finalsCount).equals(ec.getFinalsCount())) {
                    ec.setFinalsCount(finalsCount);
                    eventClassRepository.save(ec);
                }
                boolean zombie = finalsCount >= 2 && raceFormatService.shikabaneConfig(ec)
                        .map(ShikabaneConfig::zombieRound).orElse(false);
                for (int f = finalsCount - 1; f >= 0; f--) {
                    // The zombie round runs after the lower mains and just before A
                    if (zombie && f == 0) {
                        sequenceStart = persistFinal(ec, BumpUpSeedingService.ZOMBIE_LETTER, finalsCount + 1,
                                sequenceStart, 1, marker);
                    }
                    // The A final, or every final when the event says so, is run in legs
                    int legs = legsScope.appliesTo(f) ? Math.max(1, raceFormatService.finalLegs(ec)) : 1;
                    sequenceStart = persistFinal(ec, String.valueOf((char) ('A' + f)), f + 1, sequenceStart, legs,
                            marker);
                }
            }
            return sequenceStart;
        }

        /**
         * One final in a round of its own, with an empty grid; returns the next free sequence in the event. A final
         * of {@code legs} legs has that many races in its round, numbered as heats 1 to {@code legs}.
         */
        private int persistFinal(EventClass ec, String finalLetter, int roundNumber, int sequence, int legs,
                                 Integer finalsRound) {
            Round round = new Round();
            round.setEventId(eventId);
            round.setType(RoundType.FINAL);
            round.setDaySpanId(spanFor(ec, legs));
            round.setRoundNumber(roundNumber);
            round.setSequenceInEvent(sequence);
            round.setStatus(RoundStatus.PENDING);
            Round savedRound = roundRepository.save(round);

            for (int leg = 1; leg <= legs; leg++) {
                Race race = new Race();
                race.setRoundId(savedRound.getId());
                race.setEventClassId(ec.getId());
                race.setHeatNumber(leg);
                race.setSequenceInRound(leg);
                race.setFinalLetter(finalLetter);
                race.setFinalsRound(finalsRound);
                race.setStartType(raceFormatService.startType(ec, RoundType.FINAL));
                race.setStatus(RaceStatus.PENDING);
                // Finals start with an empty grid: BumpUpSeedingService seeds it from the
                // qualifying standings and reserves its bump slots. No placeholder rows, since
                // every race_entries row must point at a real entry (#45).
                raceRepository.save(race);
            }
            return sequence + 1;
        }

        /**
         * A class's finals count, from the request's override, then the class, then one final. A Shikabane class
         * has the mains its format says unless the request overrides, and none (the last heat is scored with the others) when it says 0.
         */
        private int resolveFinalsCount(EventClass ec) {
            Optional<ShikabaneConfig> shikabane = raceFormatService.shikabaneConfig(ec);
            if (shikabane.isPresent() && shikabane.get().mains() <= 0) {
                return 0;
            }
            ClassFinalsConfig override = classFinalsConfigs.stream()
                    .filter(c -> ec.getId().equals(c.eventClassId()))
                    .findFirst()
                    .orElse(null);
            Integer fromFormat = shikabane.map(c -> Math.min(3, c.mains())).orElse(null);
            return coalesce(override != null ? override.finalsCount() : null,
                    fromFormat != null ? fromFormat : ec.getFinalsCount(), 1);
        }

        private int coalesce(Integer... values) {
            for (Integer v : values) {
                if (v != null) return v;
            }
            return 0;
        }
    }
}
