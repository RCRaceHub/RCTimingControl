package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.ShikabaneConfig;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.round.RoundGeneratorService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Suggests how long a span should be from the entries of its classes and their race formats (#869), before any race
 * has been made. Pure: it reads only its arguments, so a test needs no Spring or database and the planner's Estimate
 * button, the Auto switch and a later review all get the same answer.
 *
 * <p>A heat span (practice, qualifying, a one-off race) needs, for each class (or each group that races its classes
 * together), {@code heats per round} times its rounds (a qualifying span's rounds are each class's own qualifying
 * heats from its format, see {@link SpanRounds}; elsewhere the group's Rounds), where the heats per round are the entries split under the
 * format's most cars per heat the way the round generator splits them. A finals span needs each class's finals as
 * its format lays them out: Bump Up the entries over the grid size less the bump spots, run once or in rounds; Points Finals the finals
 * count or cars per final, with the A final's extra legs; Shikabane its mains and zombie round; Timed its single race.
 * The gap between races is added after every race but the last. Free practice and breaks are not measured: they last
 * as long as the window says. Minutes are whole minutes, rounded up.
 */
public final class SpanLengthEstimator {

    private SpanLengthEstimator() {
    }

    /** One class's entry count and the format it races to. */
    public record ClassLoad(Long eventClassId, int entries, RaceFormatConfig format) {}

    /** A class group of a span: its rounds, whether its classes share heats, and its classes. */
    public record GroupInput(int rounds, boolean mixed, List<ClassLoad> classes) {}

    /**
     * One line of the working. {@code eventClassIds} is the class (or the classes of a mixed group), {@code races} how
     * many races it adds, {@code raceMinutes} the length of each and {@code minutes} their total without the gaps;
     * {@code working} says it in words for the planner to show.
     */
    public record Line(List<Long> eventClassIds, int entries, int races, int raceMinutes, int minutes, String working) {}

    /** The suggested length, the gaps included, and the lines it came from. */
    public record Estimate(int minutes, int gapMinutes, List<Line> lines) {}

    /**
     * Estimates a span; null when the type is not measured (free practice, a break) or nothing in it has entries.
     *
     * @param practiceHeatMinutes the span's own practice heat length, or null to use each class's format
     * @param minCarsPerHeat fewest cars worth a heat of their own, as for generating rounds
     */
    public static Estimate estimate(SpanType type, int gapSeconds, Integer practiceHeatMinutes, int minCarsPerHeat,
                                    List<GroupInput> groups) {
        if (type == SpanType.FREE_PRACTICE || type == SpanType.BREAK) {
            return null;
        }
        List<Line> lines = new ArrayList<>();
        for (GroupInput group : groups) {
            if (type == SpanType.FINALS) {
                for (ClassLoad c : group.classes()) {
                    finalsLine(c).ifPresent(lines::add);
                }
            } else if (group.mixed()) {
                int entries = group.classes().stream().mapToInt(ClassLoad::entries).sum();
                heatLine(type, practiceHeatMinutes, minCarsPerHeat,
                        SpanRounds.of(type, group.rounds(), group.classes().stream().map(ClassLoad::format).toList()), entries,
                        group.classes().stream().map(ClassLoad::eventClassId).toList(),
                        group.classes().isEmpty() ? null : group.classes().get(0).format()).ifPresent(lines::add);
            } else {
                for (ClassLoad c : group.classes()) {
                    heatLine(type, practiceHeatMinutes, minCarsPerHeat,
                            // singletonList, not List.of, because a class may have no format yet (null)
                            SpanRounds.of(type, group.rounds(), Collections.singletonList(c.format())), c.entries(),
                            List.of(c.eventClassId()), c.format()).ifPresent(lines::add);
                }
            }
        }
        int races = lines.stream().mapToInt(Line::races).sum();
        int content = lines.stream().mapToInt(Line::minutes).sum();
        if (races == 0) {
            return null;
        }
        int gap = (int) Math.ceil((races - 1) * gapSeconds / 60.0);
        return new Estimate(content + gap, gap, List.copyOf(lines));
    }

    private static Optional<Line> heatLine(SpanType type, Integer practiceHeatMinutes, int minCars, int rounds,
                                                     int entries, List<Long> ids, RaceFormatConfig format) {
        if (entries == 0 || format == null) {
            return Optional.empty();
        }
        int heatMinutes = type.isPractice() && practiceHeatMinutes != null ? practiceHeatMinutes
                : DayProgressService.heatMinutes(format, type);
        int heats = RoundGeneratorService.heatCount(entries, format.maxCarsPerHeat(), minCars);
        int races = Math.min(heats, 1_000) * Math.max(1, Math.min(rounds, 1_000));
        int minutes = races * heatMinutes;
        String working = entries + " entries, " + heats + (heats == 1 ? " heat" : " heats") + " a round × "
                + Math.max(1, rounds) + (rounds <= 1 ? " round" : " rounds") + " × " + heatMinutes + " min = " + minutes + " min"
                + (heatMinutes == 0 ? " (heats set by laps, no fixed length)" : "");
        return Optional.of(new Line(ids, entries, races, heatMinutes, minutes, working));
    }

    private static Optional<Line> finalsLine(ClassLoad c) {
        // A heats-only class (Reedy Invitational) has no finals to time
        if (c.format() != null && c.format().heatsOnly()) {
            return Optional.empty();
        }
        if (c.entries() == 0 || c.format() == null) {
            return Optional.empty();
        }
        int entries = c.entries();
        int finals;
        int rounds = 1;
        int extraLegs = 0;
        int minutes;
        switch (c.format()) {
            case TimedRaceConfig timed -> {
                finals = 1;
                minutes = timed.durationMinutes();
            }
            case BumpUpConfig bump -> {
                // The lowest final takes a full grid and each higher one its grid less the bump spots, as the finals
                // seeding lays them out
                int grid = Math.max(1, bump.gridSize());
                int fresh = Math.max(1, grid - Math.max(0, Math.min(bump.bumpSpots(), grid - 1)));
                finals = entries <= grid ? 1 : 1 + (int) Math.ceil((double) (entries - grid) / fresh);
                rounds = Math.max(1, bump.finalsRounds());
                extraLegs = Math.max(0, bump.finalLegs() - 1);
                minutes = bump.heatDurationMinutes();
            }
            case PointsFinalsConfig points -> {
                finals = points.carsPerFinal() > 0
                        ? (int) Math.ceil((double) entries / points.carsPerFinal())
                        : Math.max(1, Math.min(points.finalsCount(), entries));
                extraLegs = Math.max(0, points.finalLegs() - 1);
                minutes = points.finalDurationMinutes();
            }
            case ShikabaneConfig shikabane -> {
                finals = shikabane.mains() + (shikabane.mains() > 0 && shikabane.zombieRound() ? 1 : 0);
                minutes = shikabane.heatDurationMinutes();
            }
        }
        int races = finals * rounds + extraLegs;
        if (races == 0) {
            return Optional.empty();
        }
        String working = entries + " entries, " + finals + (finals == 1 ? " final" : " finals")
                + (rounds > 1 ? " × " + rounds + " rounds" : "") + (extraLegs > 0 ? " + " + extraLegs + " extra legs" : "")
                + " × " + minutes + " min = " + races * minutes + " min";
        return Optional.of(new Line(List.of(c.eventClassId()), entries, races, minutes, races * minutes, working));
    }
}
