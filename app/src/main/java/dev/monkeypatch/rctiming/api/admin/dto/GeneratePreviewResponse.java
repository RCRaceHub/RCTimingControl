package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.round.PlannedRoundGenerator;

import java.util.List;

/**
 * The answer of {@code POST /api/v1/admin/events/{id}/day-plan/generate-preview}: what generating would make, for the
 * planner's review screen (#885). Classes are event class ids; the screen names them from the plan it already holds.
 * {@code heatSizes} is the number of cars in each heat of a group, in heat order, and {@code heats} who is in each, in car
 * order; both are empty for a finals span.
 */
public record GeneratePreviewResponse(boolean runOrderExists, List<Span> spans, List<Check> checks) {

    /** A span that makes races, and its groups. */
    public record Span(Long spanId, List<Group> groups) {}

    /** One group's heats, or the classes a finals span makes finals for. */
    public record Group(Long eventClassId, List<Long> eventClassIds, int rounds, StartType startType,
                        List<Integer> heatSizes, List<List<HeatDriver>> heats) {}

    /** A driver in a heat: the entry id the line-up is sent back by, and the name to show. */
    public record HeatDriver(Long entryId, String name) {}

    /** Something worth a look: {@code kind} names which; {@code spanId} is null for a whole-plan check. */
    public record Check(PlannedRoundGenerator.CheckKind kind, Long spanId, List<Long> eventClassIds) {}

    /** The response for a preview the generator worked out. */
    public static GeneratePreviewResponse from(PlannedRoundGenerator.Preview preview) {
        return new GeneratePreviewResponse(preview.runOrderExists(),
                preview.spans().stream().map(s -> new Span(s.spanId(), s.groups().stream()
                        .map(g -> new Group(g.eventClassId(), g.eventClassIds(), g.rounds(), g.startType(), g.heatSizes(),
                                g.heats().stream().map(GeneratePreviewResponse::drivers).toList()))
                        .toList())).toList(),
                preview.checks().stream().map(c -> new Check(c.kind(), c.spanId(), c.eventClassIds())).toList());
    }

    private static List<HeatDriver> drivers(List<PlannedRoundGenerator.HeatDriver> heat) {
        return heat.stream().map(d -> new HeatDriver(d.entryId(), d.name())).toList();
    }
}
