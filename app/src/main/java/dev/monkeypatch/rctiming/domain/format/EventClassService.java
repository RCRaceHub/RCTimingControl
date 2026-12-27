package dev.monkeypatch.rctiming.domain.format;

import dev.monkeypatch.rctiming.domain.StateConflictException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryService;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.event.EventStatus;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClass;
import dev.monkeypatch.rctiming.domain.raceclass.RacingClassRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which classes race in an event and what format each runs to. Adding a class copies a template's config into the class
 * as its own snapshot (see {@link RaceFormatService#assignTemplateToEventClass}); every change is audit-logged. Runs in
 * a write transaction unless noted.
 */
@Service
@Transactional
public class EventClassService {

    private final EventClassRepository eventClassRepository;
    private final EventRepository eventRepository;
    private final RaceFormatTemplateRepository templateRepository;
    private final RacingClassRepository racingClassRepository;
    private final RaceFormatService raceFormatService;
    private final ObjectMapper objectMapper;
    private final AuditService audit;
    private final EntryRepository entryRepository;
    private final EntryService entryService;
    private final RaceRepository raceRepository;

    private final Clock clock;

    @Autowired
    public EventClassService(EventClassRepository eventClassRepository,
                             EventRepository eventRepository,
                             RaceFormatTemplateRepository templateRepository,
                             RacingClassRepository racingClassRepository,
                             RaceFormatService raceFormatService,
                             ObjectMapper objectMapper,
                             AuditService audit,
                             EntryRepository entryRepository,
                             EntryService entryService,
                             RaceRepository raceRepository) {
        this(eventClassRepository, eventRepository, templateRepository, racingClassRepository, raceFormatService,
             objectMapper, audit, entryRepository, entryService, raceRepository, Clock.systemUTC());
    }

    EventClassService(EventClassRepository eventClassRepository,
                      EventRepository eventRepository,
                      RaceFormatTemplateRepository templateRepository,
                      RacingClassRepository racingClassRepository,
                      RaceFormatService raceFormatService,
                      ObjectMapper objectMapper,
                      AuditService audit,
                      EntryRepository entryRepository,
                      EntryService entryService,
                      RaceRepository raceRepository,
                      Clock clock) {
        this.eventClassRepository = eventClassRepository;
        this.eventRepository = eventRepository;
        this.templateRepository = templateRepository;
        this.racingClassRepository = racingClassRepository;
        this.raceFormatService = raceFormatService;
        this.objectMapper = objectMapper;
        this.audit = audit;
        this.entryRepository = entryRepository;
        this.entryService = entryService;
        this.raceRepository = raceRepository;
        this.clock = clock;
    }

    /** Every class entered in the event; a 404 if there is no such event. */
    @ReadTransaction
    public List<EventClass> listClassesForEvent(Long eventId) {
        eventRepository.requireExists(eventId);
        return eventClassRepository.findByEventId(eventId);
    }

    /**
     * Enters a racing class in the event using a format template, and records {@code EVENT_CLASS_ADDED}. The template
     * is copied, not referenced, so later edits to it do not change this class.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if the event, class or template does not exist
     */
    public EventClass addClassToEvent(Actor actor, Long eventId, Long racingClassId, Long templateId) {
        Event event = eventRepository.getOrThrow(eventId);
        RacingClass racingClass = racingClassRepository.getOrThrow(racingClassId);
        RaceFormatTemplate template = templateRepository.getOrThrow(templateId);

        EventClass ec = raceFormatService.assignTemplateToEventClass(template);
        ec.setEventId(eventId);
        ec.setRacingClassId(racingClassId);
        EventClass saved = eventClassRepository.save(ec);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("racingClassId", racingClass.getId());
        after.put("templateId", template.getId());
        after.put("templateName", template.getName());
        audit.entry(actor, "EVENT_CLASS_ADDED").entity("event_class", saved.getId()).event(eventId)
                .summary("Added " + racingClass.getName() + " to " + event.getName()
                        + " using the format " + template.getName())
                .after(after).record();
        return saved;
    }

    /**
     * Takes a class out of the event and records {@code EVENT_CLASS_REMOVED}. Refused while any race has been
     * generated for the class, since the races and their laps would be lost; the official clears the run order first.
     * A class with entries that are not withdrawn is refused too, unless {@code withdrawEntries} is set, when those
     * entries are withdrawn first (kept, never deleted, each with an {@code ADMIN_WITHDRAW} row in the entry audit
     * log) and are left with no class. The class's RaceHub class mappings go with it, so a re-import of that RaceHub
     * class reports it as unmapped. Races are the only guard; the event's status is not checked.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if the class does not exist
     * @throws IllegalArgumentException if the class belongs to another event
     * @throws StateConflictException if races exist for the class, or it has active entries and
     *         {@code withdrawEntries} is false (HTTP 409)
     */
    public void removeClassFromEvent(Actor actor, Long eventId, Long classId, boolean withdrawEntries) {
        EventClass ec = eventClassRepository.getOrThrow(classId);
        if (!eventId.equals(ec.getEventId())) {
            throw new IllegalArgumentException("EventClass " + classId + " does not belong to event " + eventId);
        }
        String name = describe(ec);
        if (raceRepository.existsByEventClassId(classId)) {
            throw new StateConflictException("Races have been generated for " + name
                    + ". Delete the event's run order before removing the class.");
        }
        List<Entry> active = entryRepository.findActiveByEventClassId(classId);
        if (!active.isEmpty() && !withdrawEntries) {
            throw new StateConflictException(name + " has " + active.size() + " active "
                    + (active.size() == 1 ? "entry" : "entries")
                    + ". Confirm to withdraw them and remove the class.");
        }
        for (Entry entry : active) {
            entryService.adminWithdraw(entry.getId(), actor.userId(), "Class " + name + " removed from the event");
        }
        eventClassRepository.deleteById(classId);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("racingClassId", ec.getRacingClassId());
        before.put("templateId", ec.getTemplateId());
        before.put("withdrawnEntries", active.size());
        audit.entry(actor, "EVENT_CLASS_REMOVED").entity("event_class", classId).event(eventId)
                .summary("Removed " + name + " from the event"
                        + (active.isEmpty() ? "" : " and withdrew " + active.size() + " entries"))
                .before(before).record();
    }

    /**
     * Sets or, with a null or empty map, clears the class's format override, and records {@code
     * EVENT_CLASS_OVERRIDES_CHANGED}. The override is checked against the class's format before it is saved, so it
     * cannot break race generation later.
     *
     * @throws IllegalArgumentException if the class belongs to another event or the override does not fit the format
     */
    public EventClass updateOverrides(Actor actor, Long eventId, Long classId, Map<String, Object> requested) {
        EventClass ec = eventClassRepository.getOrThrow(classId);
        if (!eventId.equals(ec.getEventId())) {
            throw new IllegalArgumentException("EventClass " + classId + " does not belong to event " + eventId);
        }
        Map<String, Object> before = ec.getConfigOverride();
        Map<String, Object> override = requested == null || requested.isEmpty() ? null : new HashMap<>(requested);
        ec.setConfigOverride(override);
        // Refuse an override that does not fit the format, before races are generated from it. Clearing one needs no
        // check, so an older saved format that is now out of range can still be reset
        if (override != null) {
            raceFormatService.requireValid(effectiveConfig(ec));
        }
        EventClass saved = eventClassRepository.save(ec);
        audit.entry(actor, "EVENT_CLASS_OVERRIDES_CHANGED").entity("event_class", classId).event(ec.getEventId())
                .summary((override == null ? "Cleared the format overrides of " : "Changed the format overrides of ")
                        + describe(ec))
                .before(before).after(override).record();
        return saved;
    }

    /**
     * Gives the class another race format and records {@code EVENT_CLASS_FORMAT_CHANGED}. The new template is copied
     * as a fresh snapshot, as when the class was added, and any override of the old format is cleared because it may
     * not fit the new one. Refused once a race has been generated for the class, since the run order is built from
     * the format; the official deletes the run order first. The event's status is not checked, as in {@link #removeClassFromEvent}. The cleared override is kept in the audit row's before-state. Entries, combined race groups and RaceHub links are not
     * touched. Choosing the format the class already has re-takes the template's current values.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if the class or template does not exist
     * @throws IllegalArgumentException if the class belongs to another event
     * @throws StateConflictException if races exist for the class (HTTP 409)
     */
    public EventClass changeFormat(Actor actor, Long eventId, Long classId, Long templateId) {
        EventClass ec = eventClassRepository.getOrThrow(classId);
        if (!eventId.equals(ec.getEventId())) {
            throw new IllegalArgumentException("EventClass " + classId + " does not belong to event " + eventId);
        }
        String name = describe(ec);
        if (raceRepository.existsByEventClassId(classId)) {
            throw new StateConflictException("Races have been generated for " + name
                    + ". Delete the event's run order before changing its format.");
        }
        RaceFormatTemplate template = templateRepository.getOrThrow(templateId);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("templateId", ec.getTemplateId());
        before.put("override", ec.getConfigOverride());
        EventClass fresh = raceFormatService.assignTemplateToEventClass(template);
        ec.setConfigSnapshot(fresh.getConfigSnapshot());
        ec.setTemplateId(template.getId());
        ec.setConfigOverride(null);
        EventClass saved = eventClassRepository.save(ec);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("templateId", template.getId());
        after.put("templateName", template.getName());
        audit.entry(actor, "EVENT_CLASS_FORMAT_CHANGED").entity("event_class", classId).event(eventId)
                .summary("Changed the format of " + name + " to " + template.getName())
                .before(before).after(after).record();
        return saved;
    }

    /**
     * Copies the class's template again, as its format now stands, onto the class (#1029). Editing a template never
     * reaches an event on its own (FORMAT-06); this is the explicit step that does. Records {@code
     * EVENT_CLASS_FORMAT_CHANGED}. Refused once a race has been generated for the class, as in {@link
     * #changeFormat}. The override is kept or cleared as asked; a kept one is checked against the new format first, so
     * it cannot break race generation later.
     *
     * @param keepOverrides true to keep the class's override, false to clear it
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if the class or its template does not exist
     * @throws IllegalArgumentException if the class belongs to another event, or the kept override does not fit
     * @throws StateConflictException if races exist for the class, or its template has been deleted (HTTP 409)
     */
    public EventClass updateFromTemplate(Actor actor, Long eventId, Long classId, boolean keepOverrides) {
        EventClass ec = eventClassRepository.getOrThrow(classId);
        if (!eventId.equals(ec.getEventId())) {
            throw new IllegalArgumentException("EventClass " + classId + " does not belong to event " + eventId);
        }
        String name = describe(ec);
        if (ec.getTemplateId() == null) {
            throw new StateConflictException(name + " has no format template to update from.");
        }
        if (raceRepository.existsByEventClassId(classId)) {
            throw new StateConflictException("Races have been generated for " + name
                    + ". Delete the event's run order before updating its format.");
        }
        RaceFormatTemplate template = templateRepository.getOrThrow(ec.getTemplateId());
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("templateId", ec.getTemplateId());
        before.put("override", ec.getConfigOverride());
        ec.setConfigSnapshot(raceFormatService.assignTemplateToEventClass(template).getConfigSnapshot());
        if (!keepOverrides) {
            ec.setConfigOverride(null);
        } else if (ec.getConfigOverride() != null) {
            raceFormatService.requireValid(effectiveConfig(ec));
        }
        EventClass saved = eventClassRepository.save(ec);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("templateId", template.getId());
        after.put("templateName", template.getName());
        after.put("override", saved.getConfigOverride());
        audit.entry(actor, "EVENT_CLASS_FORMAT_CHANGED").entity("event_class", classId).event(eventId)
                .summary("Updated the format of " + name + " from " + template.getName())
                .before(before).after(after).record();
        return saved;
    }

    /**
     * Where each class's format stands against its template, for an event's class list (#1029): the template's name
     * and whether the class's own copy no longer matches the template as it is saved now. Keyed by event class id;
     * a class with no template (deleted since) is left out. Read only; it runs on the write connection with the rest of the class service, as the event page that calls it is a read of current data.
     */
    @Transactional(readOnly = true)
    public Map<Long, TemplateStatus> templateStatuses(List<EventClass> classes) {
        Map<Long, TemplateStatus> out = new LinkedHashMap<>();
        for (EventClass ec : classes) {
            if (ec.getTemplateId() == null) {
                continue;
            }
            templateRepository.findById(ec.getTemplateId()).ifPresent(t -> {
                RaceFormatConfig config = raceFormatService.assignTemplateToEventClass(t).getConfigSnapshot();
                out.put(ec.getId(), new TemplateStatus(t.getName(), config, !config.equals(ec.getConfigSnapshot()),
                        raceRepository.existsByEventClassId(ec.getId())));
            });
        }
        return out;
    }

    /**
     * A class's template: its name, the config a fresh copy would take today (scoring system applied), whether the
     * class's copy differs from that, and whether races exist for the class.
     */
    public record TemplateStatus(String templateName, RaceFormatConfig templateConfig, boolean differs,
                                 boolean hasRaces) {}

    /**
     * Which events use a format template (#1029), so the Formats page can say what a saved edit does not change:
     * the events and classes holding a copy of it, and how many classes can still be updated (no races yet). Read
     * only; 404 for an unknown template.
     */
    @Transactional(readOnly = true)
    public TemplateUsage templateUsage(Long templateId) {
        RaceFormatTemplate template = templateRepository.getOrThrow(templateId);
        RaceFormatConfig fresh = raceFormatService.assignTemplateToEventClass(template).getConfigSnapshot();
        List<EventClass> classes = eventClassRepository.findByTemplateId(templateId);
        long events = classes.stream().map(EventClass::getEventId).distinct().count();
        List<UpdatableClass> updatable = new ArrayList<>();
        for (EventClass ec : classes) {
            Event event = eventRepository.findById(ec.getEventId()).orElse(null);
            // A finished meeting is history: its classes are never offered
            if (event == null || event.getStatus() == EventStatus.COMPLETED
                    || raceRepository.existsByEventClassId(ec.getId())) {
                continue;
            }
            updatable.add(new UpdatableClass(ec.getEventId(), ec.getId(), event.getName(), describe(ec),
                    ec.getConfigOverride() != null && !ec.getConfigOverride().isEmpty(),
                    !fresh.equals(ec.getConfigSnapshot())));
        }
        return new TemplateUsage((int) events, classes.size(), updatable.size(), updatable);
    }

    /** How many events and classes use a template, and which of those classes have no races yet. */
    public record TemplateUsage(int events, int classes, int updatableClasses, List<UpdatableClass> updatable) {}

    /** A class that can still take its template again, named for the official to choose whether it should. */
    public record UpdatableClass(Long eventId, Long eventClassId, String eventName, String className,
                                 boolean hasOverride, boolean differs) {}

    /**
     * EVENT-06: Assigns the same non-null combined_race_group to every supplied event class
     * so they race together but score separately.
     *
     * @throws IllegalArgumentException if fewer than two ids are given or one belongs to another event
     */
    public List<EventClass> combineClasses(Actor actor, Long eventId, List<Long> eventClassIds) {
        if (eventClassIds == null || eventClassIds.size() < 2) {
            throw new IllegalArgumentException("At least 2 event class ids required to combine");
        }
        // The current time in milliseconds is the shared group id. Two combines would collide only if they
        // landed in the same millisecond, which officials clicking a button do not manage.
        long groupId = Instant.now(clock).toEpochMilli();

        List<EventClass> result = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Long id : eventClassIds) {
            EventClass ec = eventClassRepository.getOrThrow(id);
            if (ec.getEventId() == null || !ec.getEventId().equals(eventId)) {
                throw new IllegalArgumentException("EventClass " + id + " does not belong to event " + eventId);
            }
            ec.setCombinedRaceGroup(groupId);
            result.add(eventClassRepository.save(ec));
            names.add(describe(ec));
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("eventClassIds", eventClassIds);
        after.put("combinedRaceGroup", groupId);
        audit.entry(actor, "EVENT_CLASSES_COMBINED").entity("event", eventId).event(eventId)
                .summary("Combined " + String.join(", ", names) + " to race together and score separately")
                .after(after).record();
        return result;
    }

    /** The snapshot with the override laid over it; an override that does not fit the format is a bad request. */
    private RaceFormatConfig effectiveConfig(EventClass ec) {
        if (ec.getConfigOverride() == null || ec.getConfigOverride().isEmpty() || ec.getConfigSnapshot() == null) {
            return ec.getConfigSnapshot();
        }
        Map<String, Object> snapshotMap = objectMapper.convertValue(
                ec.getConfigSnapshot(), new TypeReference<Map<String, Object>>() {});
        snapshotMap.putAll(ec.getConfigOverride());
        try {
            return objectMapper.convertValue(snapshotMap, RaceFormatConfig.class);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new IllegalArgumentException("The format overrides do not fit the class's format: "
                    + e.getMessage(), e);
        }
    }

    /** The class's name, for an audit summary. */
    private String describe(EventClass ec) {
        return racingClassRepository.findById(ec.getRacingClassId()).map(RacingClass::getName)
                .orElse("class " + ec.getRacingClassId());
    }
}
