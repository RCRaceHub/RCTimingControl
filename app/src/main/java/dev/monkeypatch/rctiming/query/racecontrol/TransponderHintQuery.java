package dev.monkeypatch.rctiming.query.racecontrol;

import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Competitors.COMPETITORS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Entries.ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.EventClasses.EVENT_CLASSES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.Events.EVENTS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.PracticeDrivers.PRACTICE_DRIVERS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.PracticeSessions.PRACTICE_SESSIONS;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RaceEntries.RACE_ENTRIES;
import static dev.monkeypatch.rctiming.jooq.generated.tables.RacingClasses.RACING_CLASSES;

/**
 * The read side of transponder hints (#836): who has used a number before, from RCTC's own entries and practice
 * namings, and who on a race's grid could still own an unknown number. Runs on the read pool, once per unknown
 * number, from a request thread; the timing thread never calls it. Read only.
 */
@Component
@ReadTransaction
public class TransponderHintQuery {

    /**
     * The most earlier entry uses one lookup returns, newest first. High because the caller keeps one use per
     * driver: a spare number one driver used in many events must not push out another driver who used it once.
     */
    static final int ENTRY_USE_LIMIT = 200;
    /** The most practice namings one lookup returns, newest first. */
    static final int PRACTICE_USE_LIMIT = 50;

    private final DSLContext dsl;

    public TransponderHintQuery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /**
     * Earlier uses of the number: entries in any event that hold it in any of their numbers, newest event first,
     * then practice namings, newest session first. Withdrawn entries count, since the driver did carry the number.
     * The entry numbers are matched in the database by their indexes; nothing is read for other numbers.
     */
    public List<TransponderUseDto> usesOf(String number) {
        List<TransponderUseDto> uses = new ArrayList<>(dsl
                .select(
                        ENTRIES.COMPETITOR_ID,
                        DSL.coalesce(COMPETITORS.DISPLAY_NAME, DSL.val("Unknown")).as("driverName"),
                        RACING_CLASSES.NAME.as("className"),
                        EVENTS.NAME.as("eventName"),
                        EVENTS.EVENT_DATE)
                .from(ENTRIES)
                .join(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .join(EVENTS).on(EVENTS.ID.eq(ENTRIES.EVENT_ID))
                .leftJoin(EVENT_CLASSES).on(EVENT_CLASSES.ID.eq(ENTRIES.EVENT_CLASS_ID))
                .leftJoin(RACING_CLASSES).on(RACING_CLASSES.ID.eq(EVENT_CLASSES.RACING_CLASS_ID))
                .where(ENTRIES.TRANSPONDER_NUMBER.eq(number)
                        .or(ENTRIES.SECONDARY_TRANSPONDER_NUMBER.eq(number))
                        .or(ENTRIES.THIRD_TRANSPONDER_NUMBER.eq(number))
                        .or(ENTRIES.FOURTH_TRANSPONDER_NUMBER.eq(number)))
                .orderBy(EVENTS.EVENT_DATE.desc(), ENTRIES.ID.desc())
                .limit(ENTRY_USE_LIMIT)
                .fetch(r -> new TransponderUseDto(
                        r.get(ENTRIES.COMPETITOR_ID),
                        r.get("driverName", String.class),
                        r.get("className", String.class),
                        r.get("eventName", String.class),
                        Objects.toString(r.get(EVENTS.EVENT_DATE), null),
                        false)));
        uses.addAll(dsl
                .select(
                        PRACTICE_DRIVERS.COMPETITOR_ID,
                        DSL.coalesce(COMPETITORS.DISPLAY_NAME, DSL.val("Unknown")).as("driverName"),
                        PRACTICE_SESSIONS.NAME.as("sessionName"))
                .from(PRACTICE_DRIVERS)
                .join(COMPETITORS).on(COMPETITORS.ID.eq(PRACTICE_DRIVERS.COMPETITOR_ID))
                .join(PRACTICE_SESSIONS).on(PRACTICE_SESSIONS.ID.eq(PRACTICE_DRIVERS.PRACTICE_SESSION_ID))
                .where(PRACTICE_DRIVERS.TRANSPONDER_NUMBER.eq(number))
                .orderBy(PRACTICE_DRIVERS.CREATED_AT.desc(), PRACTICE_DRIVERS.ID.desc())
                .limit(PRACTICE_USE_LIMIT)
                .fetch(r -> new TransponderUseDto(
                        r.get(PRACTICE_DRIVERS.COMPETITOR_ID),
                        r.get("driverName", String.class),
                        null,
                        r.get("sessionName", String.class),
                        null,
                        true)));
        return uses;
    }

    /**
     * The drivers on the race's grid who could still own an unknown number: entries not withdrawn and not marked
     * did-not-start, in grid order. The caller drops those already being timed, which only the live race knows.
     */
    public List<RaceCandidateDto> raceCandidates(long raceId) {
        return dsl
                .select(
                        RACE_ENTRIES.ENTRY_ID,
                        ENTRIES.COMPETITOR_ID,
                        RACE_ENTRIES.CAR_NUMBER,
                        DSL.coalesce(COMPETITORS.DISPLAY_NAME, DSL.val("Unknown")).as("driverName"))
                .from(RACE_ENTRIES)
                .join(ENTRIES).on(ENTRIES.ID.eq(RACE_ENTRIES.ENTRY_ID))
                .leftJoin(COMPETITORS).on(COMPETITORS.ID.eq(ENTRIES.COMPETITOR_ID))
                .where(RACE_ENTRIES.RACE_ID.eq(raceId))
                .and(RACE_ENTRIES.DNS.isFalse())
                .and(ENTRIES.STATUS.ne(EntryStatus.WITHDRAWN.name()))
                .orderBy(RACE_ENTRIES.GRID_POSITION.asc().nullsLast())
                .fetch(r -> new RaceCandidateDto(
                        r.get(RACE_ENTRIES.ENTRY_ID),
                        r.get(ENTRIES.COMPETITOR_ID),
                        r.get("driverName", String.class),
                        Objects.toString(r.get(RACE_ENTRIES.CAR_NUMBER), null)));
    }
}
