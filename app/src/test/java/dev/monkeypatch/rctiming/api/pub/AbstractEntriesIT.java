package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.TestHttp;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorRepository;
import dev.monkeypatch.rctiming.domain.competitor.NameVisibility;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.format.StartType;
import dev.monkeypatch.rctiming.domain.race.Race;
import dev.monkeypatch.rctiming.domain.race.RaceEntry;
import dev.monkeypatch.rctiming.domain.race.RaceEntryRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.race.RaceStatus;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundRepository;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import org.jooq.DSLContext;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.monkeypatch.rctiming.jooq.generated.tables.EventClasses.EVENT_CLASSES;

/**
 * Builds a small meeting for the entries-by-race tests: the same data is read through the anonymous public
 * address and through a {@code READ} token, so the fixtures live here.
 *
 * <p>The meeting has, in run order: a finished heat (never listed), a heat of class one with Ann (two numbers), Bob
 * (four numbers), a withdrawn Carl and Dee, whose name is shown as initials; a heat of class two with Ann again, on a
 * second entry; and a B final then an A final that takes one bump-up.
 */
public abstract class AbstractEntriesIT extends AbstractIntegrationTest {

    @Autowired protected TestHttp http;
    @Autowired EventRepository events;
    @Autowired RacingClassRepository classes;
    @Autowired RoundRepository rounds;
    @Autowired RaceRepository races;
    @Autowired RaceEntryRepository raceEntries;
    @Autowired EntryRepository entries;
    @Autowired CompetitorRepository competitors;
    @Autowired DSLContext dsl;

    /** What a test needs to find in the meeting it asked for. */
    public record Meeting(long eventId, long finishedHeat, long heat, long classTwoHeat, long bFinal, long aFinal,
                   long annEntry, long annSecondEntry, long bobEntry, long carlEntry, long deeEntry) {}

    private int sequence;

    public Meeting meeting(EventStatus status) {
        String run = UUID.randomUUID().toString().substring(0, 8);
        Event event = new Event();
        event.setName("Entries " + status + " " + run);
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setStatus(status);
        event.setCreatedAt(Instant.now());
        event.setUpdatedAt(Instant.now());
        long eventId = events.save(event).getId();
        long classOne = eventClass(eventId, "One " + run);
        long classTwo = eventClass(eventId, "Two " + run);

        Competitor ann = competitor("Ann Racer " + run);
        Competitor bob = competitor("Bob Builder " + run);
        Competitor carl = competitor("Carl Gone " + run);
        Competitor dee = competitor("Dee Junior");
        dee.setNameVisibility(NameVisibility.INITIALS);
        competitors.save(dee);

        Round qualifying = round(eventId, RoundType.QUALIFIER, 1);
        long finishedHeat = race(qualifying, classOne, 1, null, RaceStatus.FINISHED, 0);
        long heat = race(qualifying, classOne, 2, null, RaceStatus.PENDING, 0);
        long classTwoHeat = race(qualifying, classTwo, 3, null, RaceStatus.PENDING, 0);
        Round finals = round(eventId, RoundType.FINAL, 2);
        long bFinal = race(finals, classOne, 1, "B", RaceStatus.PENDING, 0);
        long aFinal = race(finals, classOne, 2, "A", RaceStatus.PENDING, 1);

        Entry annOne = entry(ann, eventId, classOne, EntryStatus.CONFIRMED, "1111111", "2222222", null, null);
        Entry annTwo = entry(ann, eventId, classTwo, EntryStatus.CONFIRMED, "3333333", null, null, null);
        Entry bobOne = entry(bob, eventId, classOne, EntryStatus.CONFIRMED, "4444444", "5555555", "6666666", "7777777");
        Entry carlOne = entry(carl, eventId, classOne, EntryStatus.WITHDRAWN, "8888888", null, null, null);
        Entry deeOne = entry(dee, eventId, classOne, EntryStatus.CONFIRMED, "9999999", null, null, null);

        raceEntry(finishedHeat, annOne, 1);
        raceEntry(heat, bobOne, 2);
        raceEntry(heat, annOne, 1);
        raceEntry(heat, carlOne, 3);
        raceEntry(heat, deeOne, 4);
        raceEntry(classTwoHeat, annTwo, 1);
        raceEntry(aFinal, annOne, 1);
        raceEntry(bFinal, bobOne, 1);
        return new Meeting(eventId, finishedHeat, heat, classTwoHeat, bFinal, aFinal, annOne.getId(), annTwo.getId(),
                bobOne.getId(), carlOne.getId(), deeOne.getId());
    }

    /** Changes the primary number of an entry the way a swap on the day does. */
    public void swapPrimary(long entryId, String number) {
        Entry entry = entries.getOrThrow(entryId);
        entry.setTransponderNumberSnapshot(number);
        entry.setUpdatedAt(Instant.now());
        entries.save(entry);
    }

    public void finish(long raceId) {
        Race race = races.getOrThrow(raceId);
        race.setStatus(RaceStatus.FINISHED);
        race.setFinishedAt(Instant.now());
        races.save(race);
    }

    /** The race entry in the answer's list for {@code raceId}, or null if the race is not listed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Map race(Map body, long raceId) {
        return ((List<Map>) body.get("races")).stream()
                .filter(r -> ((Number) r.get("raceId")).longValue() == raceId).findFirst().orElse(null);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Map entryOf(Map race, long entryId) {
        return ((List<Map>) race.get("entries")).stream()
                .filter(e -> ((Number) e.get("entryId")).longValue() == entryId).findFirst().orElse(null);
    }

    private long eventClass(long eventId, String name) {
        RacingClass racingClass = new RacingClass();
        racingClass.setName(name);
        racingClass.setCreatedAt(Instant.now());
        racingClass.setUpdatedAt(Instant.now());
        long racingClassId = classes.save(racingClass).getId();
        return dsl.transactionResult(tx -> tx.dsl().insertInto(EVENT_CLASSES)
                .set(EVENT_CLASSES.EVENT_ID, eventId)
                .set(EVENT_CLASSES.RACING_CLASS_ID, racingClassId)
                .set(EVENT_CLASSES.CONFIG_SNAPSHOT, "{\"type\":\"TIMED\"}")
                .returning(EVENT_CLASSES.ID).fetchOne().get(EVENT_CLASSES.ID));
    }

    private Competitor competitor(String name) {
        Competitor c = new Competitor();
        c.setDisplayName(name);
        c.setCreatedAt(Instant.now());
        c.setUpdatedAt(Instant.now());
        return competitors.save(c);
    }

    private Round round(long eventId, RoundType type, int number) {
        Round round = new Round();
        round.setEventId(eventId);
        round.setType(type);
        round.setRoundNumber(1);
        round.setSequenceInEvent(number);
        round.setCreatedAt(Instant.now());
        round.setUpdatedAt(Instant.now());
        return rounds.save(round);
    }

    private long race(Round round, long eventClassId, int sequence, String letter, RaceStatus status, int bumpSlots) {
        Race race = new Race();
        race.setRoundId(round.getId());
        race.setEventClassId(eventClassId);
        race.setHeatNumber(1);
        race.setSequenceInRound(sequence);
        race.setFinalLetter(letter);
        race.setBumpSlots(bumpSlots);
        race.setStartType(StartType.GRID);
        race.setStatus(status);
        race.setCreatedAt(Instant.now());
        race.setUpdatedAt(Instant.now());
        if (status == RaceStatus.FINISHED) {
            race.setFinishedAt(Instant.now());
        }
        return races.save(race).getId();
    }

    private Entry entry(Competitor competitor, long eventId, long eventClassId, EntryStatus status, String primary,
                        String secondary, String third, String fourth) {
        Entry e = new Entry();
        e.setCompetitorId(competitor.getId());
        e.setEventId(eventId);
        e.setEventClassId(eventClassId);
        e.setTransponderNumberSnapshot(primary);
        e.setSecondaryTransponderNumber(secondary);
        e.setThirdTransponderNumber(third);
        e.setFourthTransponderNumber(fourth);
        e.setStatus(status);
        e.setSubmittedAt(Instant.now());
        e.setUpdatedAt(Instant.now());
        return entries.save(e);
    }

    private void raceEntry(long raceId, Entry entry, int grid) {
        RaceEntry re = new RaceEntry();
        re.setRaceId(raceId);
        re.setEntryId(entry.getId());
        re.setGridPosition(grid);
        re.setCarNumber(grid);
        raceEntries.save(re);
    }
}
