package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.result.QualifyingStandingsService;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.domain.round.dto.RoundGenerationRequest;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The officials' commands that build an event's run order and its finals grids (#139). Each runs in one
 * transaction with its audit row, so the log shows who generated the rounds or seeded the finals.
 */
@Service
@Transactional
public class EventRunOrderService {

    private final RoundGeneratorService roundGeneratorService;
    private final BumpUpSeedingService bumpUpSeedingService;
    private final QualifyingStandingsService qualifyingStandingsService;
    private final EventRepository eventRepository;
    private final EventClassRepository eventClassRepository;
    private final RacingClassRepository racingClassRepository;
    private final AuditService audit;
    private final PlannedRoundGenerator plannedRoundGenerator;
    private final ExperimentalSettingsService experimental;

    public EventRunOrderService(RoundGeneratorService roundGeneratorService,
                                BumpUpSeedingService bumpUpSeedingService,
                                QualifyingStandingsService qualifyingStandingsService,
                                EventRepository eventRepository,
                                EventClassRepository eventClassRepository,
                                RacingClassRepository racingClassRepository,
                                AuditService audit,
                                PlannedRoundGenerator plannedRoundGenerator,
                                ExperimentalSettingsService experimental) {
        this.roundGeneratorService = roundGeneratorService;
        this.bumpUpSeedingService = bumpUpSeedingService;
        this.qualifyingStandingsService = qualifyingStandingsService;
        this.eventRepository = eventRepository;
        this.eventClassRepository = eventClassRepository;
        this.racingClassRepository = racingClassRepository;
        this.audit = audit;
        this.plannedRoundGenerator = plannedRoundGenerator;
        this.experimental = experimental;
    }

    /**
     * Generates the event's rounds and heats for the first time, via {@link RoundGeneratorService}. Refused by it if
     * the event already has a run order; use {@link #regenerateRounds} to replace one.
     */
    public void generateRounds(Actor actor, RoundGenerationRequest request) {
        Event event = eventRepository.getOrThrow(request.eventId());
        roundGeneratorService.generate(request);
        recordGenerated(actor, event, request, "RUN_ORDER_GENERATED", "Generated");
    }

    /** Replaces the run order with a new one while no race has started, such as after entries or heat sizes change. */
    public void regenerateRounds(Actor actor, RoundGenerationRequest request) {
        Event event = eventRepository.getOrThrow(request.eventId());
        roundGeneratorService.regenerate(request);
        recordGenerated(actor, event, request, "RUN_ORDER_REGENERATED", "Regenerated");
    }

    /**
     * Generates the event's practice and qualifying heats and its empty finals from its day plan, via
     * {@link PlannedRoundGenerator}, and records {@code RUN_ORDER_GENERATED} (or {@code RUN_ORDER_REGENERATED} with
     * {@code replace}). With {@code replace} an existing run
     * order that has not started is thrown away first, in the same transaction, so a refused plan leaves it as it was.
     *
     * @return the number of races made
     * @throws StateConflictException (HTTP 409) when the day planner switch is off, the event already has a run order
     *                                and {@code replace} is false, or the existing one has started
     */
    public int generateFromPlan(Actor actor, Long eventId, Integer maxCarsPerHeat, int minCarsPerHeat, boolean replace) {
        if (!experimental.get().dayPlanner()) {
            throw new StateConflictException("The day planner is switched off. An admin turns it on under "
                    + "Experimental features");
        }
        Event event = eventRepository.getOrThrow(eventId);
        if (replace) {
            roundGeneratorService.clearRunOrder(eventId);
        }
        int races = plannedRoundGenerator.generate(eventId, maxCarsPerHeat, minCarsPerHeat);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("fromDayPlan", true);
        after.put("maxCarsPerHeat", maxCarsPerHeat);
        after.put("minCarsPerHeat", minCarsPerHeat);
        after.put("races", races);
        audit.entry(actor, replace ? "RUN_ORDER_REGENERATED" : "RUN_ORDER_GENERATED")
                .entity("event", event.getId()).event(event.getId())
                .summary((replace ? "Regenerated" : "Generated") + " the run order for " + event.getName()
                        + " from its day plan: " + races + " races, " + (maxCarsPerHeat == null ? "heats sized by each class's format" : "up to " + maxCarsPerHeat + " cars a heat"))
                .after(after).record();
        return races;
    }

    /**
     * What {@link #generateFromPlan} would make, without making it: the planner's review screen (#885). Read only.
     *
     * @throws StateConflictException (HTTP 409) when the day planner switch is off or the event has no plan
     */
    @ReadTransaction
    public PlannedRoundGenerator.Preview previewFromPlan(Long eventId, Integer maxCarsPerHeat, int minCarsPerHeat) {
        if (!experimental.get().dayPlanner()) {
            throw new StateConflictException("The day planner is switched off. An admin turns it on under "
                    + "Experimental features");
        }
        eventRepository.getOrThrow(eventId);
        return plannedRoundGenerator.preview(eventId, maxCarsPerHeat, minCarsPerHeat);
    }

    private void recordGenerated(Actor actor, Event event, RoundGenerationRequest request, String action, String verb) {
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("practiceRoundsCount", request.practiceRoundsCount());
        after.put("qualifyingRoundsCount", request.qualifyingRoundsCount());
        after.put("maxCarsPerHeat", request.maxCarsPerHeat());
        after.put("classFinalsConfigs", request.classFinalsConfigs());
        audit.entry(actor, action).entity("event", event.getId()).event(event.getId())
                .summary(verb + " the run order for " + event.getName() + ": "
                        + request.practiceRoundsCount() + " practice and "
                        + request.qualifyingRoundsCount() + " qualifying rounds, up to "
                        + request.maxCarsPerHeat() + " cars a heat")
                .after(after).record();
    }

    /**
     * Seeds the class's finals from its qualifying results as stored when the heats finished. Refused while no
     * qualifying heat has finished and once a final has started, because seeding replaces the finals' grids.
     * The layout is the caller's, unlike {@link AutoFinalsSeedingService}, which works it out from the class's format.
     *
     * @throws IllegalArgumentException if {@code bumpCount} is more than {@code carsPerFinal}
     * @throws EntityNotFoundException  if the class is not in the event
     */
    public void seedFinals(Actor actor, Long eventId, Long eventClassId,
                           int finalsCount, int carsPerFinal, int bumpCount) {
        if (bumpCount > carsPerFinal) {
            throw new IllegalArgumentException("bumpCount can't be more than carsPerFinal");
        }
        EventClass eventClass = eventClassRepository.findById(eventClassId)
                .filter(c -> c.getEventId().equals(eventId))
                .orElseThrow(() -> new EntityNotFoundException(
                        "Event class " + eventClassId + " not found in event " + eventId));
        List<Long> standings = qualifyingStandingsService.standingsFor(eventClassId);
        if (standings.isEmpty()) {
            throw new StateConflictException("No qualifying heat for this class has finished with a result yet");
        }
        bumpUpSeedingService.seedFinals(eventClassId, standings, finalsCount, carsPerFinal, bumpCount);
        String className = racingClassRepository.findById(eventClass.getRacingClassId())
                .map(RacingClass::getName).orElse("class " + eventClass.getRacingClassId());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("finalsCount", finalsCount);
        after.put("carsPerFinal", carsPerFinal);
        after.put("bumpCount", bumpCount);
        after.put("qualifyingOrder", standings);
        audit.entry(actor, "FINALS_SEEDED").entity("event_class", eventClassId).event(eventClass.getEventId())
                .summary("Seeded the finals for " + className + " from " + standings.size()
                        + " qualifiers (" + finalsCount + " finals, " + carsPerFinal + " cars each, "
                        + bumpCount + " bumping up)")
                .after(after).record();
    }
}
