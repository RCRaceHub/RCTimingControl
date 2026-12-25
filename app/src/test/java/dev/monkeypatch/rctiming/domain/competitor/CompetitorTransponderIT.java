package dev.monkeypatch.rctiming.domain.competitor;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.practice.PracticeDriver;
import dev.monkeypatch.rctiming.domain.practice.PracticeSession;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.QualifyingType;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.format.TimedRaceConfig;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.query.competitor.TransponderOwnerDto;
import dev.monkeypatch.rctiming.query.competitor.TransponderOwnerQuery;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The competitor's transponder list (#1177): how it fills, that it never duplicates, and who owns a number. */
class CompetitorTransponderIT extends AbstractIntegrationTest {

    @Autowired CompetitorRepository competitorRepository;
    @Autowired EntryRepository entryRepository;
    @Autowired EventRepository eventRepository;
    @Autowired RacingClassRepository racingClassRepository;
    @Autowired EventClassRepository eventClassRepository;
    @Autowired CompetitorTransponderService service;
    @Autowired dev.monkeypatch.rctiming.domain.practice.PracticeSessionRepository practiceSessionRepository;
    @Autowired dev.monkeypatch.rctiming.domain.practice.PracticeDriverRepository practiceDriverRepository;
    @Autowired CompetitorTransponderRepository transponderRepository;
    @Autowired TransponderOwnerQuery ownerQuery;

    @Test
    void savingAnEntryAddsAllItsNumbersToTheCompetitorsList() {
        Competitor sam = competitor("Sam");
        Entry entry = entry(sam, seedEventClass(), Instant.parse("2026-11-01T10:00:00Z"));
        entry.setSecondaryTransponderNumber("S2");
        entry.setThirdTransponderNumber("S3");
        entry.setFourthTransponderNumber("S4");
        entryRepository.save(entry);

        assertThat(service.list(sam.getId())).extracting(CompetitorTransponder::transponderNumber)
                .containsExactlyInAnyOrder(entry.getTransponderNumberSnapshot(), "S2", "S3", "S4");
    }

    @Test
    void anEntryKeepsAnyNumberOfNumbersInOrderAndTakesOneOffAgain() {
        Competitor sam = competitor("Sam");
        Entry entry = entry(sam, seedEventClass(), Instant.parse("2026-11-01T10:00:00Z"));
        String primary = entry.getTransponderNumberSnapshot();
        entry.setSlots(List.of(primary, "S2", "S3", "S4", "S5", "S6"));
        entryRepository.save(entry);

        assertThat(entryRepository.findById(entry.getId()).orElseThrow().slots())
                .containsExactly(primary, "S2", "S3", "S4", "S5", "S6");

        Entry loaded = entryRepository.findById(entry.getId()).orElseThrow();
        loaded.setSecondaryTransponderNumber(null);
        entryRepository.save(loaded);
        assertThat(entryRepository.findById(entry.getId()).orElseThrow().allTransponderNumbers())
                .containsExactly(primary, "S3", "S4", "S5", "S6");
        // the competitor's history keeps the number that was taken off
        assertThat(service.list(sam.getId())).extracting(CompetitorTransponder::transponderNumber).contains("S2");
    }

    @Test
    void swappingThePrimaryAndSecondaryOfOneEntryAndRepeatedNumbersSaveCleanly() {
        Competitor sam = competitor("Sam");
        Entry entry = entry(sam, seedEventClass(), Instant.parse("2026-11-01T10:00:00Z"));
        String primary = entry.getTransponderNumberSnapshot();
        entry.setSlots(List.of(primary, "S2"));
        entryRepository.save(entry);

        Entry loaded = entryRepository.findById(entry.getId()).orElseThrow();
        loaded.setSlots(List.of("S2", primary, " S2 "));
        entryRepository.save(loaded);

        assertThat(entryRepository.findById(entry.getId()).orElseThrow().allTransponderNumbers())
                .containsExactly("S2", primary);
    }

    @Test
    void savingTheSameEntryAgainOrInAnotherEventAddsNoDuplicate() {
        Competitor sam = competitor("Sam");
        Entry first = entry(sam, seedEventClass(), Instant.parse("2026-11-01T10:00:00Z"));
        String number = first.getTransponderNumberSnapshot();
        entryRepository.save(first);
        entryRepository.save(first);
        Instant laterSubmitted = Instant.now().plus(java.time.Duration.ofDays(2)).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Entry later = entry(sam, seedEventClass(), laterSubmitted);
        later.setTransponderNumberSnapshot(number);
        entryRepository.save(later);

        List<CompetitorTransponder> list = service.list(sam.getId());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).firstSeenAt()).isBefore(list.get(0).lastSeenAt());
        assertThat(list.get(0).lastSeenAt()).isEqualTo(laterSubmitted);
    }

    @Test
    void ownersOfANumberListsEveryActiveDriverNewestFirstAndSkipsOnesNoLongerInUse() {
        Competitor sam = competitor("Sam");
        Competitor jo = competitor("Jo");
        String number = "H" + unique();
        // The newest-first order needs the second add to be later than the first
        transponderRepository.recordUse(sam.getId(), number, CompetitorTransponderSource.ENTRY,
                Instant.parse("2026-11-01T10:00:00Z"), Instant.parse("2026-11-01T10:00:00Z"), false);
        service.add(jo.getId(), number, "Hire");

        assertThat(ownerQuery.ownersOf(number)).extracting(TransponderOwnerDto::displayName)
                .contains("Jo", "Sam");

        service.setActive(jo.getId(), number, false);
        assertThat(ownerQuery.ownersOf(number)).extracting(TransponderOwnerDto::displayName).containsExactly("Sam");
        // Still in the history
        assertThat(service.list(jo.getId())).hasSize(1);
    }

    @Test
    void aNumberNoLongerInUseStaysSoWhenAnEntryIsSavedAgainButComesBackWhenUsedLater() {
        Competitor sam = competitor("Sam");
        Entry entry = entry(sam, seedEventClass(), Instant.parse("2026-11-01T10:00:00Z"));
        entryRepository.save(entry);
        String number = entry.getTransponderNumberSnapshot();
        service.setActive(sam.getId(), number, false);

        entryRepository.save(entry);
        assertThat(service.list(sam.getId()).get(0).active()).isFalse();

        Entry next = entry(sam, seedEventClass(), Instant.now().plus(java.time.Duration.ofDays(1)));
        next.setTransponderNumberSnapshot(number);
        entryRepository.save(next);
        assertThat(service.list(sam.getId()).get(0).active()).isTrue();
    }

    @Test
    void addingByHandKeepsTheLabelAndBlankNumbersAreRefused() {
        Competitor sam = competitor("Sam");
        List<CompetitorTransponder> list = service.add(sam.getId(), " 777 ", "Spare");

        assertThat(list).singleElement().satisfies(t -> {
            assertThat(t.transponderNumber()).isEqualTo("777");
            assertThat(t.label()).isEqualTo("Spare");
            assertThat(t.source()).isEqualTo(CompetitorTransponderSource.MANUAL);
        });
        assertThatThrownBy(() -> service.add(sam.getId(), " ", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setActive(sam.getId(), "nope", false))
                .isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> service.list(Long.MAX_VALUE)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void movingAListToAnotherCompetitorKeepsEveryNumberOnce() {
        Competitor keep = competitor("Keep");
        Competitor dupe = competitor("Dupe");
        String shared = "M" + unique();
        String only = "O" + unique();
        Instant at = Instant.parse("2026-11-01T10:00:00Z");
        transponderRepository.recordUse(keep.getId(), shared, CompetitorTransponderSource.ENTRY, at, at, false);
        transponderRepository.recordUse(dupe.getId(), shared, CompetitorTransponderSource.ENTRY, at, at, false);
        transponderRepository.recordUse(dupe.getId(), only, CompetitorTransponderSource.ENTRY, at, at, false);
        service.setLabel(dupe.getId(), only, "Spare");
        service.setLabel(dupe.getId(), shared, "Dupe label");
        service.setLabel(keep.getId(), shared, "Keep label");

        transponderRepository.moveAll(dupe.getId(), keep.getId());

        assertThat(service.list(keep.getId())).extracting(CompetitorTransponder::transponderNumber)
                .containsExactlyInAnyOrder(shared, only);
        assertThat(service.list(dupe.getId())).isEmpty();
        assertThat(service.list(keep.getId())).extracting(CompetitorTransponder::label)
                .containsExactlyInAnyOrder("Keep label", "Spare");
    }

    @Test
    void aNumberSwappedInOnTheDayIsDatedFromThatSaveNotTheBooking() {
        Competitor sam = competitor("Sam");
        Entry entry = entry(sam, seedEventClass(), Instant.parse("2026-01-01T10:00:00Z"));
        entryRepository.save(entry);
        entry.setSecondaryTransponderNumber("SW" + unique());
        entryRepository.save(entry);

        CompetitorTransponder swapped = service.list(sam.getId()).stream()
                .filter(t -> t.transponderNumber().equals(entry.getSecondaryTransponderNumber())).findFirst().orElseThrow();
        assertThat(swapped.firstSeenAt()).isAfter(Instant.parse("2026-06-01T00:00:00Z"));
    }

    @Test
    void namingACarInPracticeAddsTheNumberToTheDriversList() {
        Competitor sam = competitor("Sam");
        PracticeSession session = new PracticeSession();
        session.setName("Spontaneous " + unique());
        session = practiceSessionRepository.save(session);
        PracticeDriver driver = new PracticeDriver();
        driver.setPracticeSessionId(session.getId());
        driver.setTransponderNumber("PR" + unique());
        driver.setCompetitorId(sam.getId());
        practiceDriverRepository.save(driver);

        assertThat(service.list(sam.getId())).singleElement().satisfies(t -> {
            assertThat(t.transponderNumber()).isEqualTo(driver.getTransponderNumber());
            assertThat(t.source()).isEqualTo(CompetitorTransponderSource.PRACTICE);
        });
    }

    @Test
    void clearingLabelsForAnAnonymiseLeavesTheNumbers() {
        Competitor sam = competitor("Sam");
        service.add(sam.getId(), "L" + unique(), "Sam's nickname spare");
        transponderRepository.clearLabels(sam.getId());

        assertThat(service.list(sam.getId())).hasSize(1).extracting(CompetitorTransponder::label).containsOnlyNulls();
    }

    private Competitor competitor(String name) {
        Competitor c = new Competitor();
        c.setDisplayName(name);
        c.setCreatedAt(Instant.now());
        c.setUpdatedAt(Instant.now());
        return competitorRepository.save(c);
    }

    private Entry entry(Competitor competitor, Long eventClassId, Instant submitted) {
        Entry entry = new Entry();
        entry.setCompetitorId(competitor.getId());
        entry.setEventId(eventClassRepository.findById(eventClassId).orElseThrow().getEventId());
        entry.setEventClassId(eventClassId);
        entry.setTransponderNumberSnapshot("P" + unique());
        entry.setStatus(EntryStatus.CONFIRMED);
        entry.setSubmittedAt(submitted);
        entry.setUpdatedAt(Instant.now());
        return entry;
    }

    private Long seedEventClass() {
        Instant now = Instant.now();
        Event event = new Event();
        event.setName("Transponder Test " + unique());
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        Long eventId = eventRepository.save(event).getId();
        RacingClass racingClass = new RacingClass();
        racingClass.setName("TestClass-" + unique());
        racingClass.setCreatedAt(now);
        racingClass.setUpdatedAt(now);
        racingClass = racingClassRepository.save(racingClass);
        EventClass eventClass = new EventClass();
        eventClass.setEventId(eventId);
        eventClass.setRacingClassId(racingClass.getId());
        eventClass.setConfigSnapshot(new TimedRaceConfig(5, StartType.GRID, QualifyingType.FASTEST_LAP, 1, 0));
        return eventClassRepository.save(eventClass).getId();
    }

    private static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
