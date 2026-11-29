package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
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
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.query.championship.ChampionshipSeedingQuery;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** A plan's first qualifying round is seeded from the championship standing, as the old generator does (#872). */
class PlannedRoundGeneratorSeedingIT extends AbstractIntegrationTest {

    private static final TimedRaceConfig RULES = new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0);

    @MockitoBean ChampionshipSeedingQuery championshipSeeding;
    @Autowired PlannedRoundGenerator generator;
    @Autowired DayPlanService dayPlans;
    @Autowired EventRepository eventRepository;
    @Autowired RacingClassRepository racingClassRepository;
    @Autowired EventClassRepository eventClassRepository;
    @Autowired CompetitorRepository competitorRepository;
    @Autowired EntryRepository entryRepository;
    @Autowired RoundRepository roundRepository;
    @Autowired RaceRepository raceRepository;
    @Autowired RaceEntryRepository raceEntryRepository;

    @Test
    void theBestChampionshipPositionTakesCarOneOfHeatOneAndDriversWithNoPointsGoLast() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Seeding " + UUID.randomUUID().toString().substring(0, 8));
        event.setEventDate(LocalDate.of(2026, 11, 29));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        Long eventId = eventRepository.save(event).getId();
        RacingClass racingClass = new RacingClass();
        racingClass.setName("Seeded-" + UUID.randomUUID().toString().substring(0, 8));
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        racingClass = racingClassRepository.save(racingClass);
        EventClass eventClass = new EventClass();
        eventClass.setEventId(eventId);
        eventClass.setRacingClassId(racingClass.getId());
        eventClass.setConfigSnapshot(RULES);
        Long classId = eventClassRepository.save(eventClass).getId();

        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Competitor competitor = new Competitor();
            competitor.setDisplayName("Seed driver " + i + " " + UUID.randomUUID().toString().substring(0, 6));
            competitor.setCreatedAt(now);
            competitor.setUpdatedAt(now);
            competitor = competitorRepository.save(competitor);
            Entry entry = new Entry();
            entry.setCompetitorId(competitor.getId());
            entry.setEventId(eventId);
            entry.setEventClassId(classId);
            entry.setTransponderNumberSnapshot(String.valueOf(5000 + i + classId * 100));
            entry.setStatus(EntryStatus.CONFIRMED);
            entry.setSubmittedAt(now);
            entry.setUpdatedAt(now);
            entries.add(entryRepository.save(entry));
        }
        // The last entered driver leads the championship; the first entered has no points at all
        Map<Long, Integer> standing = new HashMap<>();
        for (int i = 1; i < 6; i++) {
            standing.put(entries.get(i).getCompetitorId(), 6 - i);
        }
        when(championshipSeeding.positionsFor(any(), any())).thenReturn(standing);

        dayPlans.replace(eventId, new DayPlanSpec(List.of(new DayPlanSpec.Day(null, 540, List.of(
                new DayPlanSpec.Span(SpanType.QUALIFYING, null, 30, 120, true, true, false,
                        List.of(new DayPlanSpec.Group("G1", 1, false, List.of(classId), null))))))));
        generator.generate(eventId, 3, 2);

        Round round = roundRepository.findByEventIdOrderBySequenceInEvent(eventId).get(0);
        List<Race> heats = raceRepository.findByRoundIdOrderBySequenceInRound(round.getId());
        List<RaceEntry> heatOne = raceEntryRepository.findByRaceIdOrderByGridPosition(heats.get(0).getId());
        assertThat(heatOne.get(0).getEntryId()).isEqualTo(entries.get(5).getId());
        List<Long> lastHeat = raceEntryRepository.findByRaceIdOrderByGridPosition(heats.get(1).getId())
                .stream().map(RaceEntry::getEntryId).toList();
        assertThat(lastHeat).contains(entries.get(0).getId());
        assertThat(lastHeat.get(lastHeat.size() - 1)).isEqualTo(entries.get(0).getId());
    }
}
