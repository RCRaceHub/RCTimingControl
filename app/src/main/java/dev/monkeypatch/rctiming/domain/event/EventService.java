package dev.monkeypatch.rctiming.domain.event;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Race meetings: creating and editing one, moving it through its states ({@link EventStateMachineService}) and
 * turning its live feed on or off. Every change is audit-logged with the official who made it.
 */
@Service
@Transactional
public class EventService {

    private final EventRepository eventRepository;
    private final RaceRepository raceRepository;
    private final EventStateMachineService stateMachineService;
    private final ApplicationEventPublisher events;
    private final AuditService audit;

    public EventService(EventRepository eventRepository,
                        RaceRepository raceRepository,
                        EventStateMachineService stateMachineService,
                        ApplicationEventPublisher events,
                        AuditService audit) {
        this.eventRepository = eventRepository;
        this.raceRepository = raceRepository;
        this.stateMachineService = stateMachineService;
        this.events = events;
        this.audit = audit;
    }

    /** Creates an event in DRAFT and records {@code EVENT_CREATED}. */
    public Event create(Actor actor, String name, LocalDate eventDate, Long trackId) {
        Event event = new Event();
        event.setName(name);
        event.setEventDate(eventDate);
        event.setTrackId(trackId);
        event.setStatus(EventStatus.DRAFT);
        Event saved = eventRepository.save(event);
        audit.entry(actor, "EVENT_CREATED").entity("event", saved.getId()).event(saved.getId())
                .summary("Created event " + saved.getName())
                .after(detailsOf(saved)).record();
        return saved;
    }

    /**
     * Changes an event's name, date and track and records {@code EVENT_UPDATED}. The name and date can only change
     * while the event is in DRAFT. The track can be assigned or changed at any point until the event is COMPLETED,
     * because a meeting is often started before anyone has picked the track. A request that repeats the current name
     * and date and changes only the track is therefore accepted after DRAFT.
     *
     * @throws IllegalStateTransitionException if the name or date changes outside DRAFT, or the track changes once
     *                                         the event is COMPLETED (HTTP 409)
     */
    public Event update(Actor actor, Long id, String name, LocalDate eventDate, Long trackId) {
        Event event = eventRepository.getOrThrow(id);
        if (event.getStatus() == EventStatus.COMPLETED) {
            throw new IllegalStateTransitionException("A completed event can no longer be changed");
        }
        boolean draft = event.getStatus() == EventStatus.DRAFT;
        if (!draft && (!Objects.equals(event.getName(), name) || !Objects.equals(event.getEventDate(), eventDate))) {
            throw new IllegalStateTransitionException(
                "The name and date can only be updated while the event is in DRAFT status");
        }
        Map<String, Object> before = detailsOf(event);
        event.setName(name);
        event.setEventDate(eventDate);
        event.setTrackId(trackId);
        Event saved = eventRepository.save(event);
        audit.entry(actor, "EVENT_UPDATED").entity("event", id).event(id)
                .summary("Changed the details of event " + saved.getName())
                .before(before).after(detailsOf(saved)).record();
        return saved;
    }

    /**
     * Moves the event to {@code targetStatus} and records {@code EVENT_<status>}. Moving to COMPLETED also publishes an
     * {@link EventCompleted}.
     *
     * <p>Completing is refused while any of the event's races is on the grid, running or stopped, since the day's
     * results, backup and export would be taken without it. An official can still finish or abandon such a race
     * (or take a grid call back to pending) from race control, so the event can always be completed afterwards.
     * Races never started are not in the way.
     *
     * @throws IllegalStateTransitionException if the state machine does not allow the move, or the event is being
     *                                         completed while a race is under way (HTTP 409)
     */
    public Event transition(Actor actor, Long id, EventStatus targetStatus) {
        Event event = eventRepository.getOrThrow(id);
        EventStatus from = event.getStatus();
        if (targetStatus == EventStatus.COMPLETED && raceRepository.existsInProgressAtEvent(id)) {
            throw new IllegalStateTransitionException("A race is still on the grid, running or stopped. "
                    + "Finish or abandon it in race control before completing the event.");
        }
        stateMachineService.transition(event, targetStatus);
        Event saved = eventRepository.save(event);
        boolean completed = targetStatus == EventStatus.COMPLETED;
        // Closing the day starts a backup and a results export that name nobody, so the reason is recorded here
        audit.entry(actor, "EVENT_" + targetStatus).entity("event", id).event(id)
                .summary("Moved event " + saved.getName() + " from " + from + " to " + targetStatus
                        + (completed ? ", which starts a backup and a results export" : ""))
                .before(from).after(targetStatus).record();
        if (completed) {
            events.publishEvent(new EventCompleted(event.getId()));
        }
        return saved;
    }

    /**
     * Turns the live feed (#28) on or off for the event's races, recording the switch only when it changes.
     *
     * @return whether the feed is now on
     */
    public boolean setLiveFeedEnabled(Actor actor, Long id, boolean enabled) {
        Event event = eventRepository.getOrThrow(id);
        boolean before = event.isLiveFeedEnabled();
        if (before == enabled) {
            return enabled;
        }
        event.setLiveFeedEnabled(enabled);
        eventRepository.save(event);
        audit.entry(actor, "LIVE_FEED_SWITCHED").entity("event", id).event(id)
                .summary("Turned the live feed " + (enabled ? "on" : "off") + " for " + event.getName())
                .before(before).after(enabled).record();
        return enabled;
    }

    /**
     * Chooses how practice is ranked on the live top board for the event, recording the change only when it differs.
     * Runs in its own transaction on the write connection.
     *
     * @return the ranking now in force
     */
    public PracticeRanking setPracticeRanking(Actor actor, Long id, PracticeRanking ranking) {
        Event event = eventRepository.getOrThrow(id);
        PracticeRanking before = event.getPracticeRanking();
        if (before == ranking) {
            return ranking;
        }
        event.setPracticeRanking(ranking);
        eventRepository.save(event);
        audit.entry(actor, "PRACTICE_RANKING_CHANGED").entity("event", id).event(id)
                .summary("Ranked practice by " + ranking.label().toLowerCase() + " for " + event.getName())
                .before(before.name()).after(ranking.name()).record();
        return ranking;
    }

    /**
     * Chooses which finals are run in legs for the event, recording the change only when it differs. It is read when
     * the rounds are generated, so finals that already exist keep their legs. Runs in its own transaction on the
     * write connection.
     *
     * @return the scope now in force
     */
    public FinalLegsScope setFinalLegsScope(Actor actor, Long id, FinalLegsScope scope) {
        Event event = eventRepository.getOrThrow(id);
        FinalLegsScope before = event.getFinalLegsScope();
        if (before == scope) {
            return scope;
        }
        event.setFinalLegsScope(scope);
        eventRepository.save(event);
        audit.entry(actor, "FINAL_LEGS_SCOPE_CHANGED").entity("event", id).event(id)
                .summary("Set finals in legs to \"" + scope.label() + "\" for " + event.getName())
                .before(before.name()).after(scope.name()).record();
        return scope;
    }

    /**
     * Sets how the event uses scrutineering (#1156), recording the change only when it differs.
     *
     * @return the mode now in force
     */
    public ScrutineeringMode setScrutineeringMode(Actor actor, Long id, ScrutineeringMode mode) {
        Event event = eventRepository.getOrThrow(id);
        ScrutineeringMode before = event.getScrutineeringMode();
        if (before == mode) {
            return mode;
        }
        event.setScrutineeringMode(mode);
        eventRepository.save(event);
        audit.entry(actor, "SCRUTINEERING_MODE_CHANGED").entity("event", id).event(id)
                .summary("Set scrutineering to \"" + mode.label() + "\" for " + event.getName())
                .before(before.name()).after(mode.name()).record();
        return mode;
    }

    /** Sets how auto run (#338) paces the event, recording the change only when something differs. */
    public Event setAutoRunSettings(Actor actor, Long id, int gapSeconds,
                                 boolean holdBeforeFinals, boolean autoStart) {
        Event event = eventRepository.getOrThrow(id);
        if (event.getAutoRunGapSeconds() == gapSeconds && event.isAutoRunHoldBeforeFinals() == holdBeforeFinals
                && event.isAutoRunAutoStart() == autoStart) {
            return event;
        }
        Map<String, Object> before = Map.of("gapSeconds", event.getAutoRunGapSeconds(),
                "holdBeforeFinals", event.isAutoRunHoldBeforeFinals(), "autoStart", event.isAutoRunAutoStart());
        event.setAutoRunGapSeconds(gapSeconds);
        event.setAutoRunHoldBeforeFinals(holdBeforeFinals);
        event.setAutoRunAutoStart(autoStart);
        Event saved = eventRepository.save(event);
        audit.entry(actor, "AUTO_RUN_SETTINGS_CHANGED").entity("event", id).event(id)
                .summary("Changed the auto run settings for " + event.getName())
                .before(before).after(Map.of("gapSeconds", gapSeconds, "holdBeforeFinals", holdBeforeFinals,
                        "autoStart", autoStart))
                .record();
        return saved;
    }

    /**
     * The statuses the event may move to from where it is, for the admin screen. Pure: it reads the event it is
     * given and touches no table, so it takes part in no transaction and never waits for the write connection.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Set<EventStatus> allowedMoves(Event event) {
        return stateMachineService.allowedMoves(event);
    }

    /** The event, read in a read-only transaction. Throws a 404 if there is none. */
    @ReadTransaction
    public Event findByIdOrThrow(Long id) {
        return eventRepository.getOrThrow(id);
    }

    private static Map<String, Object> detailsOf(Event e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", e.getName());
        m.put("eventDate", e.getEventDate() == null ? null : e.getEventDate().toString());
        m.put("trackId", e.getTrackId());
        return m;
    }
}
