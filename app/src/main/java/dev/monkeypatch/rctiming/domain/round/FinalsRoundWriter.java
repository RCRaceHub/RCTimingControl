package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.FinalLegsScope;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final EntryRepository entryRepository;

    FinalsRoundWriter(RoundRepository roundRepository, RaceRepository raceRepository,
                      EventClassRepository eventClassRepository, RaceFormatService raceFormatService,
                      EventRepository eventRepository, EntryRepository entryRepository) {
        this.roundRepository = roundRepository;
        this.raceRepository = raceRepository;
        this.eventClassRepository = eventClassRepository;
        this.raceFormatService = raceFormatService;
        this.eventRepository = eventRepository;
        this.entryRepository = entryRepository;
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
        Map<Long, List<SpanWindow>> chains = new HashMap<>();
        if (daySpanId != null) {
            eventClasses.forEach(ec -> chains.put(ec.getId(), List.of(new SpanWindow(daySpanId, Long.MAX_VALUE, 0))));
        }
        return persist(eventId, plan(eventId, eventClasses, classFinalsConfigs, chains), sequenceStart);
    }

    /**
     * One finals span's room for races: its id, its length and the gap left between races, in milliseconds. A class
     * whose finals are planned in several spans (they start on one day and finish on the next) runs as one
     * continuous set of finals; its rounds fill the first span until its length is used and carry on in the next.
     */
    record SpanWindow(Long spanId, long budgetMs, long gapMs) {}

    /** One final waiting to be written: the class, its letter and round number, its legs and the span it runs in. */
    record Slot(EventClass eventClass, String finalLetter, int roundNumber, int legs, Integer finalsRound,
                Long spanId) {}

    /**
     * Works out every final of {@code eventClasses} in running order, and the finals span each runs in, without
     * writing anything. A class's {@code chains} entry lists the finals spans it is planned in; its finals fill the
     * first until that span's time is used and then carry on in the next, the last taking whatever is left. Time
     * used is shared by every class in a span. A class with no entry has no span, as in the old generator.
     */
    List<Slot> plan(Long eventId, List<EventClass> eventClasses, List<ClassFinalsConfig> classFinalsConfigs,
                    Map<Long, List<SpanWindow>> chains) {
        return new Run(eventId, eventClasses, classFinalsConfigs, chains).slots();
    }

    /**
     * Writes the {@code slots} given, in order, one round each, with their races and an empty grid.
     *
     * @param sequenceStart the first free sequence number in the event
     * @return the next free sequence number in the event
     */
    int persist(Long eventId, List<Slot> slots, int sequenceStart) {
        int sequence = sequenceStart;
        for (Slot slot : slots) {
            sequence = persistFinal(slot, eventId, sequence);
        }
        return sequence;
    }

    /** One final in a round of its own, with an empty grid; returns the next free sequence in the event. */
    private int persistFinal(Slot slot, Long eventId, int sequence) {
        EventClass ec = slot.eventClass();
        Round round = new Round();
        round.setEventId(eventId);
        round.setType(RoundType.FINAL);
        round.setDaySpanId(slot.spanId());
        round.setRoundNumber(slot.roundNumber());
        round.setSequenceInEvent(sequence);
        round.setStatus(RoundStatus.PENDING);
        Round savedRound = roundRepository.save(round);

        for (int leg = 1; leg <= slot.legs(); leg++) {
            Race race = new Race();
            race.setRoundId(savedRound.getId());
            race.setEventClassId(ec.getId());
            race.setHeatNumber(leg);
            race.setSequenceInRound(leg);
            race.setFinalLetter(slot.finalLetter());
            race.setFinalsRound(slot.finalsRound());
            race.setStartType(raceFormatService.startType(ec, RoundType.FINAL));
            race.setStatus(RaceStatus.PENDING);
            // Finals start with an empty grid: BumpUpSeedingService seeds it from the
            // qualifying standings and reserves its bump slots. No placeholder rows, since
            // every race_entries row must point at a real entry (#45).
            raceRepository.save(race);
        }
        return sequence + 1;
    }

    /** One call's inputs, shared by the methods that work out the finals. */
    private class Run {
        private final Long eventId;
        private final List<EventClass> eventClasses;
        private final List<ClassFinalsConfig> classFinalsConfigs;
        private final Map<Long, List<SpanWindow>> chains;
        private final List<Slot> slots = new ArrayList<>();
        /** Time already given out in each span, and the place each class has reached in its own spans. */
        private final Map<Long, Long> usedMs = new HashMap<>();
        private final Map<Long, Integer> chainPosition = new HashMap<>();

        Run(Long eventId, List<EventClass> eventClasses, List<ClassFinalsConfig> classFinalsConfigs,
            Map<Long, List<SpanWindow>> chains) {
            this.eventId = eventId;
            // A heats-only class (Reedy Invitational) is decided by its heats and gets no finals
            this.eventClasses = eventClasses.stream().filter(ec -> !raceFormatService.heatsOnly(ec)).toList();
            this.classFinalsConfigs = classFinalsConfigs;
            this.chains = chains;
        }

        List<Slot> slots() {
            // One round per final. Finals run lowest first (C, then B, then A), the bump-ups from each going
            // into the next. The rounds are made in reverse letter order so the lowest final gets the earliest
            // sequenceInEvent; the round number still follows the letter (A is 1).
            FinalLegsScope legsScope = eventRepository.findById(eventId)
                    .map(Event::getFinalLegsScope).orElse(FinalLegsScope.A_ONLY);
            // Every class runs a round of finals before any class starts its next one (#865)
            int mostRounds = eventClasses.stream().mapToInt(this::finalsRounds).max().orElse(1);
            for (int finalsRound = 1; finalsRound <= mostRounds; finalsRound++) {
                planFinalsRound(finalsRound, legsScope);
            }
            return slots;
        }

        /** The span for a final of {@code legs} races, moving on to the next span of the class once this one is full. */
        private Long spanFor(EventClass ec, int legs) {
            List<SpanWindow> chain = chains.get(ec.getId());
            if (chain == null || chain.isEmpty()) {
                return null;
            }
            Long duration = chain.size() == 1 ? null : raceFormatService.raceDurationMs(ec, RoundType.FINAL);
            int position = chainPosition.getOrDefault(ec.getId(), 0);
            SpanWindow window = chain.get(position);
            long cost = legs * ((duration == null ? 0 : duration) + window.gapMs());
            while (position < chain.size() - 1 && usedMs.getOrDefault(window.spanId(), 0L) > 0
                    && usedMs.get(window.spanId()) + cost > window.budgetMs()) {
                window = chain.get(++position);
            }
            chainPosition.put(ec.getId(), position);
            usedMs.merge(window.spanId(), cost, Long::sum);
            return window.spanId();
        }

        private int finalsRounds(EventClass ec) {
            return Math.max(1, raceFormatService.finalsRounds(ec));
        }

        /** Adds the finals of every class that has this round of finals. */
        private void planFinalsRound(int finalsRound, FinalLegsScope legsScope) {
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
                        addFinal(ec, BumpUpSeedingService.ZOMBIE_LETTER, finalsCount + 1, 1, marker);
                    }
                    // The A final, or every final when the event says so, is run in legs
                    int legs = legsScope.appliesTo(f) ? Math.max(1, raceFormatService.finalLegs(ec)) : 1;
                    addFinal(ec, String.valueOf((char) ('A' + f)), f + 1, legs, marker);
                }
            }
        }

        private void addFinal(EventClass ec, String finalLetter, int roundNumber, int legs, Integer finalsRound) {
            slots.add(new Slot(ec, finalLetter, roundNumber, legs, finalsRound, spanFor(ec, legs)));
        }

        /**
         * A class's finals count, from the request's override, then the class, then one final, raised to what the entered
         * drivers need at the format's own grid size (an official cannot plan fewer finals than the field fits). A Shikabane class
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
            int base = coalesce(override != null ? override.finalsCount() : null,
                    fromFormat != null ? fromFormat : ec.getFinalsCount(), 1);
            // Calculate finals grows the count to fit the field anyway, so the plan shows those finals from the start
            return fromFormat != null ? base : Math.max(base, finalsForField(ec));
        }

        /**
         * The finals the class's entered drivers need at the format's own grid size, so that a bump-up or Points
         * Finals class with more drivers than one grid holds is planned with its B, C and so on from the start
         * instead of waiting for Calculate finals to add them. Zero when the format fixes no grid or cannot be read.
         */
        private int finalsForField(EventClass ec) {
            try {
                RaceFormatConfig config = raceFormatService.getEffectiveConfig(ec);
                int field = entryRepository.findActiveByEventClassId(ec.getId()).size();
                if (field == 0) {
                    return 0;
                }
                return AutoFinalsSeedingService.finalsNeeded(config, field, null);
            } catch (RuntimeException e) {
                // A class whose format cannot be read keeps the finals count it had
                return 0;
            }
        }

        private int coalesce(Integer... values) {
            for (Integer v : values) {
                if (v != null) return v;
            }
            return 0;
        }
    }
}
