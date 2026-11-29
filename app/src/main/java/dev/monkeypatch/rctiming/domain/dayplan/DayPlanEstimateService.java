package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.round.dto.RoundGenerationRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out a suggested length for every measured span of an event's plan (#869), from the confirmed entries of
 * the span's classes and the classes' formats, by {@link SpanLengthEstimator}. Read only. Called by
 * {@code DayPlanController} for the planner's Estimate button and its Auto spans, on a request thread, in one
 * transaction. It reads the event's current class formats and the entries of the classes in the plan, never the plan
 * itself, which arrives in the request.
 */
@Service
public class DayPlanEstimateService {

    /**
     * A span's suggestion; {@code estimate} is null when the span is not measured or has nothing to measure. Spans are
     * answered in plan order across all days, so the caller matches them by position.
     */
    public record SpanSuggestion(SpanLengthEstimator.Estimate estimate) {}

    private final DayPlanService dayPlans;
    private final EntryRepository entries;

    public DayPlanEstimateService(DayPlanService dayPlans, EntryRepository entries) {
        this.dayPlans = dayPlans;
        this.entries = entries;
    }

    /**
     * The suggestion for each span of {@code plan}, which is the planner's current, possibly unsaved, layout, so the
     * answer follows edits not yet saved. A class's format is the one the plan sets for it, else the one it has now.
     *
     * @param minCarsPerHeat fewest cars worth a heat of their own; null for the generator's default
     */
    @Transactional(readOnly = true)
    public List<SpanSuggestion> estimate(Long eventId, DayPlanSpec plan, Integer minCarsPerHeat) {
        int minCars = minCarsPerHeat != null ? minCarsPerHeat : RoundGenerationRequest.DEFAULT_MIN_CARS_PER_HEAT;
        Map<Long, RaceFormatConfig> current = dayPlans.get(eventId).classFormats();
        Map<Long, Integer> confirmed = new HashMap<>();
        List<SpanSuggestion> out = new ArrayList<>();
        for (DayPlanSpec.Day day : plan.days()) {
            for (DayPlanSpec.Span span : day.spans()) {
                List<SpanLengthEstimator.GroupInput> groups = new ArrayList<>();
                for (DayPlanSpec.Group group : span.groups()) {
                    List<SpanLengthEstimator.ClassLoad> classes = new ArrayList<>();
                    for (Long classId : group.eventClassIds()) {
                        int count = confirmed.computeIfAbsent(classId, id ->
                                entries.findByEventClassIdAndStatus(id, EntryStatus.CONFIRMED).size());
                        RaceFormatConfig format = plan.classFormats().getOrDefault(classId,
                                current.getOrDefault(classId, group.rules()));
                        classes.add(new SpanLengthEstimator.ClassLoad(classId, count, format));
                    }
                    // A plan sent by hand could ask for any number of rounds
                    groups.add(new SpanLengthEstimator.GroupInput(Math.min(group.rounds(), 100), group.mixClasses(), classes));
                }
                out.add(new SpanSuggestion(SpanLengthEstimator.estimate(span.type(), span.gapSeconds(),
                        span.heatMinutes(), minCars, groups)));
            }
        }
        return List.copyOf(out);
    }
}
