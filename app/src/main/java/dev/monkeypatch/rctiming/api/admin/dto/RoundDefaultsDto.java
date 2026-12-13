package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.domain.round.RoundDefaultsService.ClassDefaults;
import dev.monkeypatch.rctiming.domain.round.RoundDefaultsService.RoundDefaults;

import java.util.List;

/**
 * The response of {@code GET /api/v1/admin/events/{id}/round-defaults}: the numbers to start the round generator's
 * form from, worked out from the event's classes and their formats. The fields match {@link GenerateRoundsRequest}.
 *
 * @param practiceRoundsCount   practice rounds to start with
 * @param qualifyingRoundsCount qualifying rounds to start with
 * @param maxCarsPerHeat        the most cars in a heat to start with
 * @param minCarsPerHeat        the fewest cars worth a heat of their own
 * @param classes               each class's finals and stagger gap to start with
 * @param practiceRoundsSource  where the practice number came from, in words, for the screen (#1030)
 * @param qualifyingRoundsSource where the qualifying number came from
 * @param maxCarsPerHeatSource  where the heat size came from
 */
public record RoundDefaultsDto(int practiceRoundsCount, int qualifyingRoundsCount, int maxCarsPerHeat,
                               int minCarsPerHeat, List<ClassDto> classes, String practiceRoundsSource,
                               String qualifyingRoundsSource, String maxCarsPerHeatSource) {

    /** One class's starting numbers. */
    public record ClassDto(Long eventClassId, int finalsCount, int staggerIntervalSeconds) {
        static ClassDto from(ClassDefaults c) {
            return new ClassDto(c.eventClassId(), c.finalsCount(), c.staggerSeconds());
        }
    }

    /** The response for the suggestion the service worked out. */
    public static RoundDefaultsDto from(RoundDefaults d) {
        return new RoundDefaultsDto(d.practiceRounds(), d.qualifyingRounds(), d.maxCarsPerHeat(),
                d.minCarsPerHeat(), d.classes().stream().map(ClassDto::from).toList(),
                d.sources().practiceRounds(), d.sources().qualifyingRounds(), d.sources().maxCarsPerHeat());
    }
}
