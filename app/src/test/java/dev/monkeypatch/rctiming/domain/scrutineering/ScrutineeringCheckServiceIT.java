package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestAuth;
import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.ScrutineeringMode;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The class checklist, the event's copy of it and the recording of checks (#1156). */
class ScrutineeringCheckServiceIT extends AbstractIntegrationTest {

    @Autowired ScrutineeringChecklistService checklists;
    @Autowired ScrutineeringCheckService checks;
    @Autowired ExperimentalSettingsService experiments;
    @Autowired EventRepository events;
    @Autowired RacingClassRepository racingClasses;
    @Autowired EventClassRepository eventClasses;
    @Autowired CompetitorRepository competitors;
    @Autowired EntryRepository entries;
    @Autowired TestAuth testAuth;

    private Actor actor;
    private Event event;
    private Long racingClassId;
    private Long eventClassId;

    @AfterEach
    void switchOff() {
        experiments.save(actor, Map.of());
    }

    @Test
    void anEventTakesItsOwnCopyOfTheTemplateAndLaterEditsLeaveItAlone() {
        seed(ScrutineeringMode.RECORD);
        checklists.saveTemplate(actor, racingClassId, List.of(item("Weight", ScrutineeringCarryOver.ONCE)));
        List<ScrutineeringItem> copy = checklists.forEventClass(eventClassId);

        checklists.saveTemplate(actor, racingClassId, List.of(item("Weight", ScrutineeringCarryOver.ONCE),
                item("Tyres", ScrutineeringCarryOver.ONCE)));

        assertThat(copy).extracting(ScrutineeringItem::getName).containsExactly("Weight");
        assertThat(checklists.forEventClass(eventClassId)).extracting(ScrutineeringItem::getName)
                .containsExactly("Weight");
        assertThat(checklists.template(racingClassId)).hasSize(2);
    }

    @Test
    void anEntryIsClearedOnceEveryItemForEveryoneHasAPass() {
        seed(ScrutineeringMode.RECORD);
        checklists.saveTemplate(actor, racingClassId, List.of(item("Weight", ScrutineeringCarryOver.ONCE),
                item("Tyres", ScrutineeringCarryOver.ONCE)));
        List<ScrutineeringItem> list = checklists.forEventClass(eventClassId);
        Long entryId = entry();

        assertThat(checks.isCleared(entryId, null)).isFalse();
        checks.record(actor, entryId, list.get(0).getId(), null, ScrutineeringResult.PASS, false, null);
        assertThat(checks.isCleared(entryId, null)).isFalse();
        checks.record(actor, entryId, list.get(1).getId(), null, ScrutineeringResult.PASS, false, null);
        assertThat(checks.isCleared(entryId, null)).isTrue();
    }

    @Test
    void aLaterFailureClearsNothingAndKeepsTheHistory() {
        seed(ScrutineeringMode.RECORD);
        checklists.saveTemplate(actor, racingClassId, List.of(item("Weight", ScrutineeringCarryOver.ONCE)));
        Long itemId = checklists.forEventClass(eventClassId).get(0).getId();
        Long entryId = entry();

        checks.record(actor, entryId, itemId, null, ScrutineeringResult.PASS, false, null);
        checks.record(actor, entryId, itemId, null, ScrutineeringResult.FAIL, false, "  1570 g  ");

        assertThat(checks.statusFor(entryId, null)).singleElement().satisfies(s -> {
            assertThat(s.state()).isEqualTo(ScrutineeringCheckService.ItemState.FAILED);
            assertThat(s.note()).isEqualTo("1570 g");
        });
        assertThat(checks.isCleared(entryId, null)).isFalse();
    }

    @Test
    void aPassForOneHeatDoesNotCoverAnotherRace() {
        seed(ScrutineeringMode.RECORD);
        checklists.saveTemplate(actor, racingClassId, List.of(item("Battery", ScrutineeringCarryOver.EVERY_HEAT)));
        Long itemId = checklists.forEventClass(eventClassId).get(0).getId();
        Long entryId = entry();

        checks.record(actor, entryId, itemId, null, ScrutineeringResult.PASS, false, null);

        assertThat(checks.isCleared(entryId, 999L)).isFalse();
    }

    @Test
    void recordingIsRefusedWhileTheEventIsOffOrTheSwitchIsOff() {
        seed(ScrutineeringMode.OFF);
        checklists.saveTemplate(actor, racingClassId, List.of(item("Weight", ScrutineeringCarryOver.ONCE)));
        Long itemId = checklists.forEventClass(eventClassId).get(0).getId();
        Long entryId = entry();

        assertThatThrownBy(() -> checks.record(actor, entryId, itemId, null, ScrutineeringResult.PASS, false, null))
                .isInstanceOf(StateConflictException.class);

        event.setScrutineeringMode(ScrutineeringMode.RECORD);
        events.save(event);
        experiments.save(actor, Map.of());
        assertThatThrownBy(() -> checks.record(actor, entryId, itemId, null, ScrutineeringResult.PASS, false, null))
                .as("the experiment switch is off").isInstanceOf(StateConflictException.class);
    }

    private void seed(ScrutineeringMode mode) {
        actor = Actor.official(testAuth.createUser(java.util.Set.of(Role.ADMIN)).getId());
        experiments.save(actor, Map.of("scrutineering", true));
        Instant now = Instant.now();
        event = new Event();
        event.setName("Scrutineering " + unique());
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setScrutineeringMode(mode);
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        event = events.save(event);
        RacingClass racingClass = new RacingClass();
        racingClass.setName("Scrut-" + unique());
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        racingClassId = racingClasses.save(racingClass).getId();
        EventClass eventClass = new EventClass();
        eventClass.setEventId(event.getId());
        eventClass.setRacingClassId(racingClassId);
        eventClass.setConfigSnapshot(new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0));
        eventClassId = eventClasses.save(eventClass).getId();
    }

    private Long entry() {
        Instant now = Instant.now();
        Competitor competitor = new Competitor();
        competitor.setDisplayName("Driver " + unique());
        competitor.setCreatedAt(now);
        competitor.setUpdatedAt(now);
        competitor = competitors.save(competitor);
        Entry entry = new Entry();
        entry.setCompetitorId(competitor.getId());
        entry.setEventId(event.getId());
        entry.setEventClassId(eventClassId);
        entry.setTransponderNumberSnapshot("1" + unique().substring(0, 5).replaceAll("[^0-9]", "7"));
        entry.setStatus(EntryStatus.CONFIRMED);
        entry.setSubmittedAt(now);
        entry.setUpdatedAt(now);
        return entries.save(entry).getId();
    }

    private static ScrutineeringItem item(String name, ScrutineeringCarryOver carryOver) {
        ScrutineeringItem item = new ScrutineeringItem();
        item.setName(name);
        item.setCarryOver(carryOver);
        return item;
    }

    private static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
