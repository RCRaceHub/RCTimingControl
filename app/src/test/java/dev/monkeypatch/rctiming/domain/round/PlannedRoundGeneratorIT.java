package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanService;
import dev.monkeypatch.rctiming.domain.dayplan.DayPlanSpec;
import dev.monkeypatch.rctiming.domain.dayplan.SpanType;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.RaceFormatTemplate;
import dev.monkeypatch.rctiming.domain.format.RaceFormatTemplateRepository;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.query.racecontrol.DayProgressQuery;
import dev.monkeypatch.rctiming.domain.racecontrol.RaceControlService;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Heats made from a saved day plan (#872). */
class PlannedRoundGeneratorIT extends AbstractIntegrationTest {

    private static final TimedRaceConfig RULES = new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);

    @Autowired PlannedRoundGenerator generator;
    @Autowired dev.monkeypatch.rctiming.domain.dayplan.DayPlanEstimateService estimates;
    @Autowired DayPlanService dayPlans;
    @Autowired EventRepository eventRepository;
    @Autowired RacingClassRepository racingClassRepository;
    @Autowired EventClassRepository eventClassRepository;
    @Autowired RaceFormatTemplateRepository templateRepository;
    @Autowired CompetitorRepository competitorRepository;
    @Autowired EntryRepository entryRepository;
    @Autowired RoundRepository roundRepository;
    @Autowired RaceRepository raceRepository;
    @Autowired RaceEntryRepository raceEntryRepository;
    @Autowired EventRunOrderService runOrder;
    @Autowired DayProgressQuery dayProgressQuery;
    @Autowired RaceControlService raceControlService;
    @Autowired PracticeSeedingService practiceSeeding;
    @Autowired HeatMoveService heatMoves;
    @Autowired dev.monkeypatch.rctiming.domain.race.ResultSnapshotRepository snapshotRepository;

    @Test
    void aBumpUpClassIsPlannedWithEnoughFinalsForItsEntriesFromTheStart() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 12);
        // A grid of 6 with 2 bump spots holds 6, then 4 more per final above it: 12 drivers need three finals
        BumpUpConfig bumpUp = new BumpUpConfig(3, 5, 2, 6, 2, StartType.GRID, StartType.GRID, QualifyingType.FTQ,
                2, 5, 1, 0, 6);
        EventClass eventClass = eventClassRepository.findById(classId).orElseThrow();
        eventClass.setConfigSnapshot(bumpUp);
        eventClassRepository.save(eventClass);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 3, false, List.of(classId), null))),
                new DayPlanSpec.Span(SpanType.FINALS, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), null))))))));

        generator.generate(eventId, 6, 2);

        List<String> letters = raceRepository.findByEventClassIdAndRoundType(classId, RoundType.FINAL).stream()
                .map(Race::getFinalLetter).sorted().toList();
        assertThat(letters).containsExactly("A", "B", "C");
    }

    @Test
    void skippingASpanAbandonsItsUnstartedRacesAndKeepsStartedOnes() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 3);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 3, false, List.of(classId), RULES))))))));
        generator.generate(eventId, 4, 2);
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        Race running = raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(0).getId()).get(0);
        running.setStatus(RaceStatus.RUNNING);
        raceRepository.save(running);

        int abandoned = raceControlService.skipSpan(Actor.system("test"),
                eventId, spanId);

        assertThat(abandoned).isEqualTo(2);
        assertThat(raceRepository.findById(running.getId()).orElseThrow().getStatus())
                .isEqualTo(RaceStatus.RUNNING);
        Race later = raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(1).getId()).get(0);
        assertThat(later.getStatus()).isEqualTo(RaceStatus.FINISHED);
        assertThat(later.getAbandonedAt()).isNotNull();
        assertThatThrownBy(() -> raceControlService.skipSpan(
                Actor.system("test"), eventId, spanId))
                .isInstanceOf(StateConflictException.class);
    }

    @Test
    void previewShowsTheHeatsGeneratingWouldMakeAndWritesNothing() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 7);
        Long emptyClass = newClassWithEntries(eventId, 0);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 2, false, List.of(classId, emptyClass), RULES))))))));

        PlannedRoundGenerator.Preview preview = generator.preview(eventId, 4, 2);

        assertThat(preview.runOrderExists()).isFalse();
        assertThat(preview.spans()).hasSize(1);
        PlannedRoundGenerator.GroupPreview group = preview.spans().get(0).groups().get(0);
        assertThat(group.eventClassId()).isEqualTo(classId);
        assertThat(group.rounds()).isEqualTo(2);
        assertThat(group.heatSizes()).containsExactlyInAnyOrder(4, 3);
        assertThat(preview.checks()).extracting(PlannedRoundGenerator.Check::kind)
                .containsExactly(PlannedRoundGenerator.CheckKind.NO_ENTRIES);
        assertThat(preview.checks().get(0).eventClassIds()).containsExactly(emptyClass);
        assertThat(roundRepository.existsByEventId(eventId)).isFalse();
    }

    @Test
    void generateUsesTheHeatsAnOfficialArrangedOnTheReviewScreen() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 7);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        PlannedRoundGenerator.GroupPreview group = generator.preview(eventId, 4, 2).spans().get(0).groups().get(0);
        assertThat(group.heats().stream().flatMap(List::stream).map(PlannedRoundGenerator.HeatDriver::name))
                .allMatch(name -> !name.isBlank());
        List<Long> first = group.heats().get(0).stream().map(PlannedRoundGenerator.HeatDriver::entryId).toList();
        List<Long> second = group.heats().get(1).stream().map(PlannedRoundGenerator.HeatDriver::entryId).toList();
        // Move the first heat's last driver to the end of the second heat
        List<Long> newFirst = first.subList(0, first.size() - 1);
        List<Long> newSecond = new ArrayList<>(second);
        newSecond.add(first.get(first.size() - 1));

        generator.generate(eventId, 4, 2, List.of(new PlannedRoundGenerator.HeatLineup(spanId, classId,
                List.of(newFirst, newSecond))));

        List<Race> races = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .flatMap(r -> raceRepository.findByRoundIdOrderBySequenceInRound(r.getId()).stream()).toList();
        assertThat(raceEntryRepository.findByRaceIdOrderByGridPosition(races.get(0).getId()))
                .extracting(RaceEntry::getEntryId).containsExactlyElementsOf(newFirst);
        assertThat(raceEntryRepository.findByRaceIdOrderByGridPosition(races.get(1).getId()))
                .extracting(RaceEntry::getEntryId).containsExactlyElementsOf(newSecond);
    }

    @Test
    void anArrangedLineupThatNoLongerHoldsTheSameDriversIsRefusedAndWritesNothing() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 5);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        List<Long> entryIds = generator.preview(eventId, 8, 2).spans().get(0).groups().get(0).heats().get(0).stream()
                .map(PlannedRoundGenerator.HeatDriver::entryId).toList();

        assertThatThrownBy(() -> generator.generate(eventId, 8, 2, List.of(new PlannedRoundGenerator.HeatLineup(
                spanId, classId, List.of(entryIds.subList(1, entryIds.size()))))))
                .isInstanceOf(StateConflictException.class);
        assertThat(roundRepository.existsByEventId(eventId)).isFalse();
    }

    @Test
    void aLineupWithADriverTwiceOrForAGroupThePlanLacksIsRefused() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 4);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        List<Long> ids = generator.preview(eventId, 8, 2).spans().get(0).groups().get(0).heats().get(0).stream()
                .map(PlannedRoundGenerator.HeatDriver::entryId).toList();
        List<Long> twice = new ArrayList<>(ids);
        twice.set(0, ids.get(1));

        assertThatThrownBy(() -> generator.generate(eventId, 8, 2, List.of(
                new PlannedRoundGenerator.HeatLineup(spanId, classId, List.of(twice)))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> generator.generate(eventId, 8, 2, List.of(
                new PlannedRoundGenerator.HeatLineup(spanId + 99, classId, List.of(ids)))))
                .isInstanceOf(StateConflictException.class);
        assertThat(roundRepository.existsByEventId(eventId)).isFalse();
    }

    @Test
    void previewHeatSizesMatchTheRacesGenerateMakes() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 9);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));
        PlannedRoundGenerator.Preview preview = generator.preview(eventId, 4, 2);

        generator.generate(eventId, 4, 2);

        List<Integer> made = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .flatMap(r -> raceRepository.findByRoundIdOrderBySequenceInRound(r.getId()).stream())
                .map(race -> raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId()).size()).toList();
        assertThat(made).containsExactlyInAnyOrderElementsOf(preview.spans().get(0).groups().get(0).heatSizes());
    }

    @Test
    void previewSaysThereIsNothingToGenerateWhenNoHeatSpanHasADriver() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 0);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));

        assertThat(generator.preview(eventId, 4, 2).checks()).extracting(PlannedRoundGenerator.Check::kind)
                .contains(PlannedRoundGenerator.CheckKind.NOTHING_TO_GENERATE);
    }

    @Test
    void previewFlagsAHeatSmallerThanTheFewestCarsWorthAHeatAndSaysWhenARunOrderExists() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 2);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));
        generator.generate(eventId, 4, 2);

        PlannedRoundGenerator.Preview preview = generator.preview(eventId, 4, 3);

        assertThat(preview.runOrderExists()).isTrue();
        assertThat(preview.checks()).extracting(PlannedRoundGenerator.Check::kind)
                .containsExactly(PlannedRoundGenerator.CheckKind.SMALL_HEAT);
    }

    @Test
    void savingThePlanAgainKeepsRoundsLinkedToSpansThatStayInPlace() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 3);
        DayPlanSpec.Group group = new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(group)))))));
        generator.generate(eventId, 4, 2);

        // The same span with a longer window, then a plan without any qualifying span
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 90, 120, false, true, false, List.of(group)))))));
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId))
                .extracting(Round::getDaySpanId).containsOnly(spanId);

        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.FINALS, null, 90, 120, false, true, false, List.of(group)))))));
        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId))
                .extracting(Round::getDaySpanId).containsOnlyNulls();
    }

    @Test
    void aSpanThatOnlyGainsAClassKeepsItsRounds() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 3);
        Long lateClass = newClassWithEntries(eventId, 2);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));
        generator.generate(eventId, 4, 2);

        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId, lateClass), RULES))))))));

        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId))
                .extracting(Round::getDaySpanId).containsOnly(spanId);
    }

    @Test
    void swappingTwoSpansOfOneTypeLeavesTheirRoundsUnlinkedRatherThanCrossed() {
        Long eventId = newEvent();
        Long classA = newClassWithEntries(eventId, 3);
        Long classB = newClassWithEntries(eventId, 3);
        DayPlanSpec.Span first = new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false,
                List.of(new DayPlanSpec.Group("A", 1, false, List.of(classA), RULES)));
        DayPlanSpec.Span second = new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false,
                List.of(new DayPlanSpec.Group("B", 1, false, List.of(classB), RULES)));
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(first, second)))));
        generator.generate(eventId, 4, 2);
        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId))
                .extracting(Round::getDaySpanId).doesNotContainNull();

        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(second, first)))));

        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId))
                .extracting(Round::getDaySpanId).containsOnlyNulls();
    }

    /** Practice then qualifying for one class of four drivers in two heats; returns the class's confirmed entries. */
    private List<dev.monkeypatch.rctiming.domain.entry.Entry> practiceAndQualifying(Long eventId) {
        return practiceAndQualifying(eventId, true);
    }

    /** As above, with the seeded practice span set to seed qualifying or, when false, made a timed practice. */
    private List<dev.monkeypatch.rctiming.domain.entry.Entry> practiceAndQualifying(Long eventId, boolean seeds) {
        Long classId = newClassWithEntries(eventId, 4);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.FREE_PRACTICE, null, 20, 120, false, true, false, List.of()),
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, false, true, false, null, null, seeds,
                        List.of(new DayPlanSpec.Group("P", 1, false, List.of(classId), RULES))),
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("Q", 1, false, List.of(classId), RULES))))))));
        generator.generate(eventId, 2, 1);
        return entryRepository.findByEventClassIdAndStatus(classId,
                dev.monkeypatch.rctiming.domain.entry.EntryStatus.CONFIRMED).stream()
                .sorted(java.util.Comparator.comparing(dev.monkeypatch.rctiming.domain.entry.Entry::getId)).toList();
    }

    /** Finishes the practice heats, storing the given lap times (ms) for each entry id. */
    private void finishPractice(Long eventId, Map<Long, long[]> lapsByEntry) {
        for (Round round : roundRepository.findByEventIdOrderBySequenceInEvent(eventId)) {
            if (round.getType() != dev.monkeypatch.rctiming.domain.race.RoundType.PRACTICE) {
                continue;
            }
            for (Race race : raceRepository.findByRoundIdOrderBySequenceInRound(round.getId())) {
                StringBuilder laps = new StringBuilder();
                for (dev.monkeypatch.rctiming.domain.race.RaceEntry re
                        : raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId())) {
                    long[] times = lapsByEntry.get(re.getEntryId());
                    for (int i = 0; i < times.length; i++) {
                        laps.append(laps.length() > 0 ? "," : "").append(String.format(
                                "{\"lapNumber\":%d,\"entryId\":%d,\"position\":1,\"lapTimeMs\":%d}",
                                i + 1, re.getEntryId(), times[i]));
                    }
                }
                race.setStatus(RaceStatus.FINISHED);
                raceRepository.save(race);
                dev.monkeypatch.rctiming.domain.race.ResultSnapshot snapshot =
                        new dev.monkeypatch.rctiming.domain.race.ResultSnapshot();
                snapshot.setRaceId(race.getId());
                snapshot.setFinishedAt(java.time.Instant.now());
                snapshot.setPositionsJson("[]");
                snapshot.setLapHistoryJson("[" + laps + "]");
                snapshot.setCreatedAt(java.time.Instant.now());
                snapshotRepository.save(snapshot);
            }
        }
    }

    /** The qualifying heats of the event's first qualifying round, in heat order. */
    private List<Race> qualifyingRaces(Long eventId) {
        Round qualifying = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .filter(r -> r.getType() == dev.monkeypatch.rctiming.domain.race.RoundType.QUALIFIER).findFirst()
                .orElseThrow();
        return raceRepository.findByRoundIdOrderBySequenceInRound(qualifying.getId());
    }

    /** The entry ids of each qualifying heat of the event, in car order, heat by heat. */
    private List<List<Long>> qualifyingHeats(Long eventId) {
        List<List<Long>> heats = new java.util.ArrayList<>();
        Round qualifying = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .filter(r -> r.getType() == dev.monkeypatch.rctiming.domain.race.RoundType.QUALIFIER).findFirst()
                .orElseThrow();
        for (Race race : raceRepository.findByRoundIdOrderBySequenceInRound(qualifying.getId())) {
            heats.add(raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId()).stream()
                    .sorted(java.util.Comparator.comparing(dev.monkeypatch.rctiming.domain.race.RaceEntry::getCarNumber))
                    .map(dev.monkeypatch.rctiming.domain.race.RaceEntry::getEntryId).toList());
        }
        return heats;
    }

    @Test
    void seedingQualifyingFromPracticeDealsTheFastestLapsAcrossTheHeats() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        // Fastest lap order: e2, e1, e3, e4
        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000}, e.get(1).getId(), new long[] {50_000},
                e.get(2).getId(), new long[] {80_000}, e.get(3).getId(), new long[] {90_000}));

        assertThat(practiceSeeding.seedQualifyingFromPractice(actor, eventId))
                .isEqualTo(new PracticeSeedingService.Seeded(4, 0));

        assertThat(qualifyingHeats(eventId)).containsExactly(
                List.of(e.get(1).getId(), e.get(3).getId()), List.of(e.get(0).getId(), e.get(2).getId()));
    }

    @Test
    void seedingFromPracticeLeavesALockedDriverOnTheirPlace() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        List<List<Long>> before = qualifyingHeats(eventId);
        // The slowest driver would move; lock them where they are
        Long slowest = e.get(3).getId();
        int heatIndex = before.get(0).contains(slowest) ? 0 : 1;
        int place = before.get(heatIndex).indexOf(slowest);
        heatMoves.setLocked(actor, qualifyingRaces(eventId).get(heatIndex).getId(), slowest, true);
        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000}, e.get(1).getId(), new long[] {50_000},
                e.get(2).getId(), new long[] {80_000}, slowest, new long[] {40_000}));

        practiceSeeding.seedQualifyingFromPractice(actor, eventId);

        List<List<Long>> after = qualifyingHeats(eventId);
        assertThat(after.get(heatIndex).get(place)).isEqualTo(slowest);
        assertThat(after.stream().mapToInt(List::size).sum()).isEqualTo(4);
        assertThat(after.stream().flatMap(List::stream)).doesNotHaveDuplicates();
    }

    @Test
    void seedingFromPracticeLeavesALockedHeatAsItIs() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        List<List<Long>> before = qualifyingHeats(eventId);
        heatMoves.setLocked(actor, qualifyingRaces(eventId).get(0).getId(), null, true);
        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000}, e.get(1).getId(), new long[] {50_000},
                e.get(2).getId(), new long[] {80_000}, e.get(3).getId(), new long[] {90_000}));

        practiceSeeding.seedQualifyingFromPractice(actor, eventId);

        assertThat(qualifyingHeats(eventId)).containsExactly(before.get(0), before.get(1));
    }

    @Test
    void regeneratingTheRunOrderPutsALockedDriverBackInTheirHeat() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        // Four drivers deal as [e0, e3] and [e1, e2]; lock e3 in heat 1
        Long locked = e.get(3).getId();
        assertThat(qualifyingHeats(eventId).get(0)).contains(locked);
        heatMoves.setLocked(actor, qualifyingRaces(eventId).get(0).getId(), locked, true);
        // Without e0 the deal would put e3 in heat 2
        var withdrawn = entryRepository.findById(e.get(0).getId()).orElseThrow();
        withdrawn.setStatus(dev.monkeypatch.rctiming.domain.entry.EntryStatus.WITHDRAWN);
        entryRepository.save(withdrawn);

        runOrder.generateFromPlan(actor, eventId, 2, 1, true);

        List<List<Long>> heats = qualifyingHeats(eventId);
        // The deal gives heats of 1 and 2 cars; e3 takes heat 1 and the driver they displace goes to heat 2
        assertThat(heats.get(0)).containsExactly(locked);
        assertThat(heats.get(1)).containsExactlyInAnyOrder(e.get(1).getId(), e.get(2).getId());
        assertThat(raceEntryRepository.findByRaceIdAndEntryId(qualifyingRaces(eventId).get(0).getId(), locked))
                .get().extracting(dev.monkeypatch.rctiming.domain.race.RaceEntry::isLocked).isEqualTo(true);
    }

    @Test
    void regeneratingTheRunOrderKeepsALockedHeatWithItsDrivers() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        List<List<Long>> before = qualifyingHeats(eventId);
        heatMoves.setLocked(actor, qualifyingRaces(eventId).get(1).getId(), null, true);
        var withdrawn = entryRepository.findById(e.get(0).getId()).orElseThrow();
        withdrawn.setStatus(dev.monkeypatch.rctiming.domain.entry.EntryStatus.WITHDRAWN);
        entryRepository.save(withdrawn);

        runOrder.generateFromPlan(actor, eventId, 2, 1, true);

        assertThat(qualifyingRaces(eventId).get(1).isLocked()).isTrue();
        assertThat(qualifyingHeats(eventId).get(1)).containsExactlyInAnyOrderElementsOf(before.get(1));
    }

    @Test
    void aLockOnADriverWhoWasWithdrawnIsDroppedWithoutStoppingTheRegenerate() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        Long locked = e.get(3).getId();
        heatMoves.setLocked(actor, qualifyingRaces(eventId).get(0).getId(), locked, true);
        var withdrawn = entryRepository.findById(locked).orElseThrow();
        withdrawn.setStatus(dev.monkeypatch.rctiming.domain.entry.EntryStatus.WITHDRAWN);
        entryRepository.save(withdrawn);

        runOrder.generateFromPlan(actor, eventId, 2, 1, true);

        assertThat(qualifyingHeats(eventId).stream().flatMap(List::stream)).doesNotContain(locked).hasSize(3);
        assertThat(qualifyingRaces(eventId)).noneMatch(Race::isLocked);
    }

    @Test
    void aTimedPracticeIsRacedButDoesNotSeedQualifying() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId, false);
        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000}, e.get(1).getId(), new long[] {50_000},
                e.get(2).getId(), new long[] {80_000}, e.get(3).getId(), new long[] {90_000}));

        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId))
                .anyMatch(r -> r.getType() == dev.monkeypatch.rctiming.domain.race.RoundType.PRACTICE);
        assertThatThrownBy(() -> practiceSeeding.seedQualifyingFromPractice(actor, eventId))
                .isInstanceOf(StateConflictException.class).hasMessageContaining("timed practice does not count");
    }

    @Test
    void theEventsPracticeRankingDecidesWhatCountsAsQuickest() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var event = eventRepository.findById(eventId).orElseThrow();
        event.setPracticeRanking(dev.monkeypatch.rctiming.domain.event.PracticeRanking.BEST_2);
        eventRepository.save(event);
        var e = practiceAndQualifying(eventId);
        // e2 has the single fastest lap, but e1 is quickest over 2 laps in a row
        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000, 70_000, 70_000},
                e.get(1).getId(), new long[] {50_000, 200_000, 200_000},
                e.get(2).getId(), new long[] {80_000, 80_000, 80_000},
                e.get(3).getId(), new long[] {90_000, 90_000, 90_000}));

        practiceSeeding.seedQualifyingFromPractice(actor, eventId);

        // Quickest over two laps: e1, e3, e4, e2, so heat 1 is e1 and e2, heat 2 is e3 and e4
        assertThat(qualifyingHeats(eventId)).containsExactly(
                List.of(e.get(0).getId(), e.get(1).getId()), List.of(e.get(2).getId(), e.get(3).getId()));
    }

    @Test
    void seedingIsRefusedBeforePracticeFinishesAndOnceQualifyingHasBeenCalled() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        assertThatThrownBy(() -> practiceSeeding.seedQualifyingFromPractice(actor, eventId))
                .isInstanceOf(StateConflictException.class).hasMessageContaining("No practice lap times");

        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000}, e.get(1).getId(), new long[] {50_000},
                e.get(2).getId(), new long[] {80_000}, e.get(3).getId(), new long[] {90_000}));
        Round qualifying = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .filter(r -> r.getType() == dev.monkeypatch.rctiming.domain.race.RoundType.QUALIFIER)
                .findFirst().orElseThrow();
        Race called = raceRepository.findByRoundIdOrderBySequenceInRound(qualifying.getId()).get(0);
        called.setStatus(RaceStatus.GRID);
        raceRepository.save(called);

        assertThatThrownBy(() -> practiceSeeding.seedQualifyingFromPractice(actor, eventId))
                .isInstanceOf(StateConflictException.class).hasMessageContaining("called or started");
    }

    @Test
    void seedingTwiceChangesNothingAndAWithdrawnDriverIsLeftOutOfTheDeal() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        var e = practiceAndQualifying(eventId);
        // e4 is the fastest in practice but has withdrawn since the heats were made
        finishPractice(eventId, Map.of(e.get(0).getId(), new long[] {70_000}, e.get(1).getId(), new long[] {50_000},
                e.get(2).getId(), new long[] {80_000}, e.get(3).getId(), new long[] {40_000}));
        var withdrawn = e.get(3);
        withdrawn.setStatus(dev.monkeypatch.rctiming.domain.entry.EntryStatus.WITHDRAWN);
        entryRepository.save(withdrawn);

        var first = practiceSeeding.seedQualifyingFromPractice(actor, eventId);
        List<List<Long>> afterFirst = qualifyingHeats(eventId);
        var second = practiceSeeding.seedQualifyingFromPractice(actor, eventId);

        assertThat(first.drivers()).isEqualTo(3);
        assertThat(second).isEqualTo(first);
        assertThat(qualifyingHeats(eventId)).isEqualTo(afterFirst);
        assertThat(afterFirst.stream().flatMap(List::stream).toList())
                .contains(e.get(0).getId(), e.get(1).getId(), e.get(2).getId());
        // The quickest of those three, e2, leads heat 1
        assertThat(afterFirst.get(0).get(0)).isEqualTo(e.get(1).getId());
    }

    @Test
    void dayProgressQueryCountsRacesBySpan() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 3);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 2, false, List.of(classId), RULES))))))));
        generator.generate(eventId, 4, 2);
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        Round first = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).get(0);
        Race race = raceRepository.findByRoundIdOrderBySequenceInRound(first.getId()).get(0);
        race.setStatus(RaceStatus.FINISHED);
        raceRepository.save(race);

        var counts = dayProgressQuery.racesBySpan(eventId);

        assertThat(counts).containsOnlyKeys(spanId);
        assertThat(counts.get(spanId).total()).isEqualTo(2);
        assertThat(counts.get(spanId).started()).isEqualTo(1);
        assertThat(counts.get(spanId).finished()).isEqualTo(1);
    }

    @Test
    void qualifyingRoundsRepeatEachGroupsHeatsAndRunOneGroupAfterTheOtherEvenIfSavedInterlaced() {
        Long eventId = newEvent();
        Long big = newClassWithEntries(eventId, 7);   // splits into 2 heats at a maximum of 4 cars
        Long small = newClassWithEntries(eventId, 3); // one heat
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of(
                        new DayPlanSpec.Group("Big", 2, false, List.of(big), RULES),
                        new DayPlanSpec.Group("Small", 1, false, List.of(small), null))))))));

        int races = generator.generate(eventId, 4, 2);

        assertThat(races).isEqualTo(2 * 2 + 1);
        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        assertThat(rounds).extracting(Round::getType).containsOnly(RoundType.QUALIFIER);
        assertThat(rounds).extracting(Round::getRoundNumber).containsExactly(1, 2);
        Long spanId = dayPlans.get(eventId).days().get(0).spans().get(0).span().getId();
        assertThat(rounds).extracting(Round::getDaySpanId).containsOnly(spanId);
        List<Race> first = raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(0).getId());
        // two heats of Big and one of Small, one group after the other: Big 1, Big 2, Small 1
        assertThat(first).extracting(Race::getEventClassId).containsExactly(big, big, small);
        assertThat(first).extracting(Race::getHeatNumber).containsExactly(1, 2, 1);
        List<Race> second = raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(1).getId());
        assertThat(second).extracting(Race::getEventClassId).containsExactly(big, big);
    }

    @Test
    void classesInAGroupRaceTheirOwnHeatsUnlessTheGroupIsMixed() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        Long b = newClassWithEntries(eventId, 3);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(a, b), null))))))));

        generator.generate(eventId, 10, 4);

        Round round = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).get(0);
        List<Race> races = raceRepository.findByRoundIdOrderBySequenceInRound(round.getId());
        assertThat(races).extracting(Race::getEventClassId).containsExactly(a, b);
        for (Race race : races) {
            assertThat(raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId())).hasSize(3);
        }
    }

    @Test
    void aMixedGroupSharesHeatsAndASeparateGroupRunsItsClassesInClassOrder() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 2);
        Long b = newClassWithEntries(eventId, 2);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("Mixed", 1, true, List.of(a, b), null))),
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("Own", 1, false, List.of(b, a), null))))))));

        generator.generate(eventId, 10, 4);

        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        List<Race> mixed = raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(0).getId());
        assertThat(mixed).hasSize(1);
        assertThat(raceEntryRepository.findByRaceIdOrderByGridPosition(mixed.get(0).getId())).hasSize(4);
        List<Race> own = raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(1).getId());
        assertThat(own).extracting(Race::getEventClassId).containsExactly(a, b);
    }

    @Test
    void aGroupsRulesBecomeItsClassesFormat() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        Long b = newClassWithEntries(eventId, 3);
        TimedRaceConfig thirty = new TimedRaceConfig(30, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("Long", 1, false, List.of(a), thirty),
                                new DayPlanSpec.Group("Short", 1, false, List.of(b), null))))))));

        generator.generate(eventId, 10, 2);

        assertThat(eventClassRepository.findById(a).orElseThrow().getConfigSnapshot()).isEqualTo(thirty);
        assertThat(eventClassRepository.findById(b).orElseThrow().getConfigSnapshot()).isNotEqualTo(thirty);
    }

    @Test
    void aFinalsSpanMakesEmptyFinalsForItsClassesAfterQualifying() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        Long empty = newClassWithEntries(eventId, 0);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), RULES))),
                new DayPlanSpec.Span(SpanType.FINALS, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("F", 1, false, List.of(a, empty), RULES))))))));

        int races = generator.generate(eventId, 10, 2);

        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        assertThat(rounds).extracting(Round::getType).containsExactly(RoundType.QUALIFIER, RoundType.FINAL);
        Round finals = rounds.get(1);
        assertThat(finals.getDaySpanId()).isNotNull().isNotEqualTo(rounds.get(0).getDaySpanId());
        List<Race> finalRaces = raceRepository.findByRoundIdOrderBySequenceInRound(finals.getId());
        assertThat(finalRaces).extracting(Race::getEventClassId).containsExactly(a);
        assertThat(finalRaces.get(0).getFinalLetter()).isEqualTo("A");
        assertThat(raceEntryRepository.findByRaceIdOrderByGridPosition(finalRaces.get(0).getId())).isEmpty();
        assertThat(races).isEqualTo(2);
    }

    @Test
    void finalsFollowTheFinalsGroupsRulesNotTheClassesOldFormat() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig points =
                new dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig(3, 2, 5, 5, StartType.GRID,
                        StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), points))),
                new DayPlanSpec.Span(SpanType.FINALS, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("F", 1, false, List.of(a), points))))))));

        generator.generate(eventId, 10, 2);

        EventClass after = eventClassRepository.findById(a).orElseThrow();
        assertThat(after.getConfigSnapshot()).isEqualTo(points);
        assertThat(after.getFinalsCount()).isEqualTo(2);
        List<Round> finals = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .filter(r -> r.getType() == RoundType.FINAL).toList();
        assertThat(finals).hasSize(2);
    }

    @Test
    void aClassInTwoFinalsSpansGetsOneSetOfFinalsThatFillsTheFirstThenTheNext() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig points =
                new dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig(3, 2, 5, 5, StartType.GRID,
                        StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);
        DayPlanSpec.Group q = new DayPlanSpec.Group("Q", 1, false, List.of(a), points);
        DayPlanSpec.Group f = new DayPlanSpec.Group("F", 1, false, List.of(a), points);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(
                new DayPlanSpec.Day(null, 540, List.of(
                        new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of(q)),
                        // Room for one 5 minute final
                        new DayPlanSpec.Span(SpanType.FINALS, null, 5, 0, true, true, false, List.of(f)))),
                new DayPlanSpec.Day(null, 540, List.of(
                        new DayPlanSpec.Span(SpanType.FINALS, null, 60, 120, true, true, false, List.of(f)))))));

        generator.generate(eventId, 10, 2);

        List<Round> finals = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).stream()
                .filter(r -> r.getType() == RoundType.FINAL).toList();
        // One set of finals, not one per span, with the lowest final first
        assertThat(finals).hasSize(2);
        Long dayOneFinals = dayPlans.get(eventId).days().get(0).spans().get(1).span().getId();
        Long dayTwoFinals = dayPlans.get(eventId).days().get(1).spans().get(0).span().getId();
        assertThat(finals).extracting(Round::getDaySpanId).containsExactly(dayOneFinals, dayTwoFinals);
    }

    @Test
    void finalsSpansShareTheirTimeBetweenClassesAndEachRoundRunsAfterItsOwnDaysEarlierSpans() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        Long b = newClassWithEntries(eventId, 3);
        dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig twoFinals =
                new dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig(3, 2, 5, 5, StartType.GRID,
                        StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);
        dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig oneFinal =
                new dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig(3, 1, 5, 5, StartType.GRID,
                        StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(
                new DayPlanSpec.Day(null, 540, List.of(
                        new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of(
                                new DayPlanSpec.Group("QA", 1, false, List.of(a), twoFinals),
                                new DayPlanSpec.Group("QB", 1, false, List.of(b), oneFinal))),
                        // Room for one 5 minute final, shared by both classes
                        new DayPlanSpec.Span(SpanType.FINALS, null, 5, 0, true, true, false, List.of(
                                new DayPlanSpec.Group("FA", 1, false, List.of(a), twoFinals),
                                new DayPlanSpec.Group("FB", 1, false, List.of(b), oneFinal))))),
                new DayPlanSpec.Day(null, 540, List.of(
                        new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false, List.of(
                                new DayPlanSpec.Group("Q2", 1, false, List.of(b), oneFinal))),
                        new DayPlanSpec.Span(SpanType.FINALS, null, 60, 120, true, true, false, List.of(
                                new DayPlanSpec.Group("FA2", 1, false, List.of(a), twoFinals))))))));

        generator.generate(eventId, 10, 2);

        Long dayOneFinals = dayPlans.get(eventId).days().get(0).spans().get(1).span().getId();
        Long dayTwoFinals = dayPlans.get(eventId).days().get(1).spans().get(1).span().getId();
        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        List<Round> finals = rounds.stream().filter(r -> r.getType() == RoundType.FINAL).toList();
        assertThat(finals).hasSize(3);
        // A's lowest final fills day one's finals; its A final no longer fits and goes to day two; B's only final
        // has no other span, so it stays on day one
        assertThat(finals).extracting(Round::getDaySpanId).containsExactlyInAnyOrder(dayOneFinals, dayOneFinals, dayTwoFinals);
        Round dayTwoRound = finals.stream().filter(r -> dayTwoFinals.equals(r.getDaySpanId())).findFirst().orElseThrow();
        Round dayTwoQualifying = rounds.stream().filter(r -> r.getType() == RoundType.QUALIFIER
                && r.getDaySpanId() != null && !r.getDaySpanId().equals(
                        dayPlans.get(eventId).days().get(0).spans().get(0).span().getId())).findFirst().orElseThrow();
        // The run order follows the plan: day two's finals come after day two's qualifying
        assertThat(dayTwoRound.getSequenceInEvent()).isGreaterThan(dayTwoQualifying.getSequenceInEvent());
    }

    @Test
    void replacingTheRunOrderMakesItAgainAndIsRefusedOnceARaceHasStarted() {
        dev.monkeypatch.rctiming.domain.audit.Actor actor = dev.monkeypatch.rctiming.domain.audit.Actor.system("test");
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), RULES))))))));

        assertThat(runOrder.generateFromPlan(actor, eventId, 10, 2, false)).isEqualTo(1);
        Long firstRound = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).get(0).getId();
        assertThat(runOrder.generateFromPlan(actor, eventId, 10, 2, true)).isEqualTo(1);
        List<Round> again = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        assertThat(again).hasSize(1);
        assertThat(again.get(0).getId()).isNotEqualTo(firstRound);

        Race race = raceRepository.findByRoundIdOrderBySequenceInRound(again.get(0).getId()).get(0);
        race.setStatus(dev.monkeypatch.rctiming.domain.race.RaceStatus.GRID);
        raceRepository.save(race);
        assertThatThrownBy(() -> runOrder.generateFromPlan(actor, eventId, 10, 2, true))
                .isInstanceOf(StateConflictException.class);
        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId)).hasSize(1);
    }

    @Test
    void aPracticeSpansOwnStartIsUsedForItsRacesAndNotForQualifying() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, true, true, false, 4, StartType.STAGGER,
                        List.of(new DayPlanSpec.Group("P", 1, false, List.of(a), RULES))),
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), RULES))))))));

        generator.generate(eventId, 10, 2);

        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        assertThat(raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(0).getId()).get(0).getStartType())
                .isEqualTo(StartType.STAGGER);
        assertThat(raceRepository.findByRoundIdOrderBySequenceInRound(rounds.get(1).getId()).get(0).getStartType())
                .isEqualTo(StartType.GRID);
    }

    @Test
    void aGroupsRulesReplaceAClassesOverrideAndKeepItsTemplateLink() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        RaceFormatTemplate template = new RaceFormatTemplate();
        template.setName("T-" + UUID.randomUUID());
        template.setConfig(RULES);
        template.setCreatedAt(Instant.now());
        template.setUpdatedAt(Instant.now());
        Long templateId = templateRepository.save(template).getId();
        EventClass ec = eventClassRepository.findById(a).orElseThrow();
        ec.setConfigSnapshot(RULES);
        ec.setConfigOverride(java.util.Map.of("durationMinutes", 7));
        ec.setTemplateId(templateId);
        eventClassRepository.save(ec);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G", 1, false, List.of(a), RULES))))))));

        generator.generate(eventId, 10, 2);

        EventClass after = eventClassRepository.findById(a).orElseThrow();
        assertThat(after.getConfigSnapshot()).isEqualTo(RULES);
        assertThat(after.getConfigOverride()).isNullOrEmpty();
        assertThat(after.getTemplateId()).isEqualTo(templateId);
    }

    @Test
    void aClassInTwoGroupsWithDifferentRulesIsRefusedWhenThePlanIsSavedAndNothingIsWritten() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        TimedRaceConfig thirty = new TimedRaceConfig(30, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);

        assertThatThrownBy(() -> dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.SEEDED_PRACTICE, null, 30, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("P", 1, false, List.of(a), RULES))),
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("Q", 1, false, List.of(a), thirty)))))))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("different rules");

        assertThat(roundRepository.findByEventIdOrderBySequenceInEvent(eventId)).isEmpty();
        assertThat(eventClassRepository.findById(a).orElseThrow().getConfigSnapshot()).isNotEqualTo(thirty);
    }

    @Test
    void aSecondGenerationAndAnEventWithoutAPlanAreRefused() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 3);
        assertThatThrownBy(() -> generator.generate(eventId, 10, 2)).isInstanceOf(StateConflictException.class);

        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(a), null))))))));
        generator.generate(eventId, 10, 2);

        assertThatThrownBy(() -> generator.generate(eventId, 10, 2)).isInstanceOf(StateConflictException.class);
    }

    @Test
    void theFirstRoundOfEverySpanIsGriddedAndNoRoundNumberRepeats() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 4);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(a), null))),
                new DayPlanSpec.Span(SpanType.BREAK, null, 30, 120, true, true, false, List.of()),
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(a), null))))))));

        generator.generate(eventId, 10, 2);

        List<Round> rounds = roundRepository.findByEventIdOrderBySequenceInEvent(eventId);
        assertThat(rounds).extracting(Round::getRoundNumber).containsExactly(1, 2);
        for (Round round : rounds) {
            Race race = raceRepository.findByRoundIdOrderBySequenceInRound(round.getId()).get(0);
            assertThat(raceEntryRepository.findByRaceIdOrderByGridPosition(race.getId()))
                    .extracting(RaceEntry::getGridPosition).doesNotContainNull();
        }
    }

    @Test
    void aDriverEnteredInTwoClassesOfOneGroupIsRefusedAndHeatSizesMustBePositive() {
        Long eventId = newEvent();
        Long a = newClassWithEntries(eventId, 2);
        Long b = newClassWithEntries(eventId, 1);
        Entry first = entryRepository.findByEventClassIdAndStatus(a, EntryStatus.CONFIRMED).get(0);
        Entry other = entryRepository.findByEventClassIdAndStatus(b, EntryStatus.CONFIRMED).get(0);
        other.setCompetitorId(first.getCompetitorId());
        entryRepository.save(other);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G1", 1, true, List.of(a, b), null))))))));

        assertThatThrownBy(() -> generator.generate(eventId, 10, 2))
                .isInstanceOf(StateConflictException.class).hasMessageContaining("more than one of its classes");
        assertThatThrownBy(() -> generator.generate(eventId, 0, 2)).isInstanceOf(IllegalArgumentException.class);
        assertThat(roundRepository.existsByEventId(eventId)).isFalse();
    }

    @Test
    void withoutAHeatSizeEachClassUsesTheMostCarsItsFormatAllows() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 13);
        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 1, false, List.of(classId), RULES))))))));

        int races = generator.generate(eventId, null, 2);

        // The format's default of 6 cars a heat: three heats for 13 drivers
        assertThat(races).isEqualTo(3);
    }

    @Test
    void estimatesASpansLengthFromItsEntriesForAPlanThatIsNotSaved() {
        Long eventId = newEvent();
        Long classId = newClassWithEntries(eventId, 13);
        DayPlanSpec plan = new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 60, 120, false, true, false, List.of(
                        new DayPlanSpec.Group("All", 2, false, List.of(classId), RULES))),
                new DayPlanSpec.Span(SpanType.BREAK, null, 30, 120, false, true, false, List.of())))));

        var suggestions = estimates.estimate(eventId, plan, null);

        // 3 heats a round, 2 rounds of 5 minutes, 5 gaps of 2 minutes
        assertThat(suggestions).hasSize(2);
        assertThat(suggestions.get(0).estimate().minutes()).isEqualTo(6 * 5 + 10);
        assertThat(suggestions.get(1).estimate()).isNull();
    }

    private Long newEvent() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Planned " + UUID.randomUUID().toString().substring(0, 8));
        event.setEventDate(LocalDate.of(2026, 11, 29));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        return eventRepository.save(event).getId();
    }

    private Long newClassWithEntries(Long eventId, int drivers) {
        Instant now = Instant.now();
        RacingClass racingClass = new RacingClass();
        racingClass.setName("Class-" + UUID.randomUUID().toString().substring(0, 8));
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        racingClass = racingClassRepository.save(racingClass);
        EventClass eventClass = new EventClass();
        eventClass.setEventId(eventId);
        eventClass.setRacingClassId(racingClass.getId());
        eventClass.setConfigSnapshot(RULES);
        Long eventClassId = eventClassRepository.save(eventClass).getId();
        List<Entry> made = new ArrayList<>();
        for (int i = 0; i < drivers; i++) {
            Competitor competitor = new Competitor();
            competitor.setDisplayName("Driver " + UUID.randomUUID().toString().substring(0, 8));
            competitor.setCreatedAt(now);
            competitor.setUpdatedAt(now);
            competitor = competitorRepository.save(competitor);
            Entry entry = new Entry();
            entry.setCompetitorId(competitor.getId());
            entry.setEventId(eventId);
            entry.setEventClassId(eventClassId);
            entry.setTransponderNumberSnapshot(String.valueOf(1000 + made.size() + eventClassId * 100));
            entry.setStatus(EntryStatus.CONFIRMED);
            entry.setSubmittedAt(now);
            entry.setUpdatedAt(now);
            made.add(entryRepository.save(entry));
        }
        return eventClassId;
    }
}
