package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.DayPlanDto;
import dev.monkeypatch.rctiming.api.admin.dto.DayPlanEstimateResponse;
import dev.monkeypatch.rctiming.api.admin.dto.GenerateFromPlanRequest;
import dev.monkeypatch.rctiming.api.admin.dto.GenerateFromPlanResponse;
import dev.monkeypatch.rctiming.api.admin.dto.GeneratePreviewResponse;
import dev.monkeypatch.rctiming.api.admin.dto.SaveDayPlanRequest;
import dev.monkeypatch.rctiming.api.admin.dto.SeedFromPracticeResponse;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanEstimateService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.round.EventRunOrderService;
import dev.monkeypatch.rctiming.domain.round.PlannedRoundGenerator;
import dev.monkeypatch.rctiming.domain.round.PracticeSeedingService;
import dev.monkeypatch.rctiming.domain.round.dto.RoundGenerationRequest;
import dev.monkeypatch.rctiming.security.AnyOfficial;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * An event's day plan (#873), under {@code /api/v1/admin/events/{eventId}/day-plan}: the day planner's
 * saved plan. Any official can read it; the race director or an admin saves it, and every save is audited. */
@RestController
@RequestMapping("/api/v1/admin/events/{eventId}/day-plan")
@AnyOfficial
public class DayPlanController {

    private final DayPlanService dayPlans;
    private final EventRunOrderService runOrder;
    private final PracticeSeedingService practiceSeeding;
    private final DayPlanEstimateService estimates;

    public DayPlanController(DayPlanService dayPlans, EventRunOrderService runOrder,
                             PracticeSeedingService practiceSeeding, DayPlanEstimateService estimates) {
        this.estimates = estimates;
        this.dayPlans = dayPlans;
        this.runOrder = runOrder;
        this.practiceSeeding = practiceSeeding;
    }

    /** The plan and what is missing from it. {@code GET}; any official; 404 when there is no such event. */
    @GetMapping
    public DayPlanDto get(@PathVariable Long eventId) {
        return DayPlanDto.from(dayPlans.get(eventId), dayPlans.problems(eventId));
    }

    /**
     * Replaces the plan. {@code PUT}; race director or admin; audited; 400 for a plan that breaks a rule, 404 when
     * there is no such event.
     */
    @Audited("audit_log")
    @PutMapping
    @DirectorOrAdmin
    public DayPlanDto save(@PathVariable Long eventId, @RequestBody @Valid SaveDayPlanRequest request) {
        return DayPlanDto.from(dayPlans.replace(CurrentOfficial.actor(), eventId, request.toSpec()), dayPlans.problems(eventId));
    }

    /**
     * Suggests a length for each span of the plan in the body, from the event's confirmed entries and the classes'
     * formats; nothing is saved. {@code POST /estimate}; any official; 404 when there is no such event. The optional
     * {@code minCarsPerHeat} query value is the generator's fewest cars for a heat of their own.
     */
    @PostMapping("/estimate")
    @AnyOfficial
    public DayPlanEstimateResponse estimate(@PathVariable Long eventId, @RequestBody @Valid SaveDayPlanRequest request,
                                            @RequestParam(required = false) Integer minCarsPerHeat) {
        if (minCarsPerHeat != null && (minCarsPerHeat < 1 || minCarsPerHeat > 64)) {
            throw new IllegalArgumentException("Heat sizes must be between 1 and 64 cars");
        }
        return DayPlanEstimateResponse.from(estimates.estimate(eventId, request.toSpec(), minCarsPerHeat));
    }

    /**
     * Makes the event's heats and empty finals from its saved plan. {@code POST /generate}; race director or admin;
     * audited; 409 when the event already has a run order.
     */
    @Audited("audit_log")
    @PostMapping("/generate")
    @DirectorOrAdmin
    public GenerateFromPlanResponse generate(@PathVariable Long eventId,
                                             @RequestBody @Valid GenerateFromPlanRequest request) {
        return generateFromPlan(eventId, request, false);
    }

    /**
     * Replaces the event's run order with one made from its plan while no race has started. {@code POST /regenerate};
     * race director or admin; audited; 409 once a race has started or has records against it.
     */
    @Audited("audit_log")
    @PostMapping("/regenerate")
    @DirectorOrAdmin
    public GenerateFromPlanResponse regenerate(@PathVariable Long eventId,
                                               @RequestBody @Valid GenerateFromPlanRequest request) {
        return generateFromPlan(eventId, request, true);
    }

    /**
     * Shows what generating would make, without making it. {@code POST /generate-preview}; any official; 409 when the
     * the event has no plan; stores nothing.
     */
    @PostMapping("/generate-preview")
    @AnyOfficial
    public GeneratePreviewResponse generatePreview(@PathVariable Long eventId,
                                                   @RequestBody @Valid GenerateFromPlanRequest request) {
        return GeneratePreviewResponse.from(runOrder.previewFromPlan(eventId, request.maxCarsPerHeat(),
                minCars(request)));
    }

    /**
     * Re-deals the qualifying heats that have not been called, fastest practice lap first. {@code POST
     * /seed-from-practice}; race director or admin; audited; 409 when practice has not
     * finished or a qualifying heat has been called.
     */
    @Audited("audit_log")
    @PostMapping("/seed-from-practice")
    @DirectorOrAdmin
    public SeedFromPracticeResponse seedFromPractice(@PathVariable Long eventId) {
        PracticeSeedingService.Seeded seeded = practiceSeeding.seedQualifyingFromPractice(CurrentOfficial.actor(), eventId);
        return new SeedFromPracticeResponse(seeded.drivers(), seeded.withoutTime());
    }

    private GenerateFromPlanResponse generateFromPlan(Long eventId, GenerateFromPlanRequest request, boolean replace) {
        return new GenerateFromPlanResponse(runOrder.generateFromPlan(CurrentOfficial.actor(), eventId,
                request.maxCarsPerHeat(), minCars(request), replace, lineups(request)));
    }

    /** The heats the official arranged by hand, as the generator takes them; none when the request has none. */
    private static List<PlannedRoundGenerator.HeatLineup> lineups(GenerateFromPlanRequest request) {
        return request.heatLineups() == null ? List.of() : request.heatLineups().stream()
                .map(l -> new PlannedRoundGenerator.HeatLineup(l.spanId(), l.eventClassId(), l.heats())).toList();
    }

    /** The request's fewest cars worth a heat, or the generator's default, so preview and generate agree. */
    private static int minCars(GenerateFromPlanRequest request) {
        return request.minCarsPerHeat() != null ? request.minCarsPerHeat()
                : RoundGenerationRequest.DEFAULT_MIN_CARS_PER_HEAT;
    }
}
