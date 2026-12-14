package dev.monkeypatch.rctiming.domain.sponsor;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.infrastructure.storage.ObjectStorageService;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import java.time.Clock;

/**
 * The sponsors of an event (#518): the list officials keep and the overlay's sponsor bar reads. Called by {@code
 * AdminEventSponsorController} (each change is one write transaction with an audit row) and by the anonymous boards
 * endpoint (reads). Logos follow the rules in {@link SponsorLogos} (PNG or JPEG up to 2 MB). Each is normalised by
 * {@code SponsorLogoProcessor} (trimmed, fitted to the sponsor bar's size, stored as PNG) and kept in object storage
 * like the club logo; a replaced or deleted sponsor's old file stays in storage. A sponsor is a business, so nothing here is personal data.
 */
@Service
@Transactional
public class EventSponsorService implements SponsorAdminService<EventSponsor> {

    private final EventSponsorRepository repository;
    private final EventRepository eventRepository;
    private final ObjectStorageService storage;
    private final AuditService audit;

    private final Clock clock;

    @Autowired
    public EventSponsorService(EventSponsorRepository repository, EventRepository eventRepository,
                               ObjectStorageService storage, AuditService audit) {
        this(repository, eventRepository, storage, audit, Clock.systemUTC());
    }

    EventSponsorService(EventSponsorRepository repository, EventRepository eventRepository,
                        ObjectStorageService storage, AuditService audit,
                        Clock clock) {
        this.repository = repository;
        this.eventRepository = eventRepository;
        this.storage = storage;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * The event's sponsors in display order.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (404) if there is no such event
     */
    @ReadTransaction
    @Override
    public List<EventSponsor> list(long eventId) {
        eventRepository.requireExists(eventId);
        return repository.findByEventId(eventId);
    }

    /**
     * Adds a sponsor at the end of the event's list.
     *
     * @throws IllegalArgumentException (400) if the name is blank or too long
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (404) if there is no such event
     */
    @Override
    public EventSponsor create(Actor actor, long eventId, String name) {
        eventRepository.requireExists(eventId);
        EventSponsor sponsor = new EventSponsor();
        sponsor.setEventId(eventId);
        sponsor.setName(SponsorLogos.cleanName(name));
        sponsor.setSortOrder(repository.findByEventId(eventId).stream()
                .mapToInt(EventSponsor::getSortOrder).max().orElse(-1) + 1);
        EventSponsor saved = repository.save(sponsor);
        audit.entry(actor, "EVENT_SPONSOR_ADDED").entity("event_sponsor", saved.getId()).event(eventId)
                .summary("Added the sponsor " + saved.getName()).record();
        return saved;
    }

    /** Renames a sponsor. @throws IllegalArgumentException (400) for a bad name; EntityNotFoundException (404) */
    @Override
    public EventSponsor rename(Actor actor, long eventId, long sponsorId, String name) {
        EventSponsor sponsor = ofEvent(eventId, sponsorId);
        String before = sponsor.getName();
        sponsor.setName(SponsorLogos.cleanName(name));
        repository.save(sponsor);
        audit.entry(actor, "EVENT_SPONSOR_RENAMED").entity("event_sponsor", sponsorId).event(eventId)
                .summary("Renamed the sponsor " + before + " to " + sponsor.getName()).record();
        return sponsor;
    }

    /**
     * Sets the order of the event's sponsors: {@code orderedIds} lists them first to last, and any left out keep
     * their relative order after them.
     *
     * @throws IllegalArgumentException (400) if an id is missing or repeated
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (404) if the event, or an id's sponsor, is not found
     */
    @Override
    public List<EventSponsor> reorder(Actor actor, long eventId, List<Long> orderedIds) {
        eventRepository.requireExists(eventId);
        List<EventSponsor> all = repository.findByEventId(eventId);
        if (orderedIds.stream().anyMatch(java.util.Objects::isNull) || orderedIds.stream().distinct().count() != orderedIds.size()) {
            throw new IllegalArgumentException("The order must list each sponsor once");
        }
        for (Long id : orderedIds) {
            ofEvent(eventId, id);
        }
        int position = 0;
        for (Long id : orderedIds) {
            for (EventSponsor sponsor : all) {
                if (sponsor.getId().equals(id)) {
                    sponsor.setSortOrder(position++);
                }
            }
        }
        for (EventSponsor sponsor : all) {
            if (!orderedIds.contains(sponsor.getId())) {
                sponsor.setSortOrder(position++);
            }
        }
        repository.saveAll(all);
        audit.entry(actor, "EVENT_SPONSORS_REORDERED").entity("event", eventId).event(eventId)
                .summary("Changed the order of the event's sponsors").record();
        return repository.findByEventId(eventId);
    }

    /** Removes a sponsor. @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (404) */
    @Override
    public void delete(Actor actor, long eventId, long sponsorId) {
        EventSponsor sponsor = ofEvent(eventId, sponsorId);
        repository.deleteById(sponsorId);
        audit.entry(actor, "EVENT_SPONSOR_REMOVED").entity("event_sponsor", sponsorId).event(eventId)
                .summary("Removed the sponsor " + sponsor.getName()).record();
    }

    /**
     * Stores the uploaded image as the sponsor's logo.
     *
     * @throws IllegalArgumentException (400) if the file is missing, not an allowed image type, over 2 MB,
     *         unreadable, too large to decode or too small
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException (404) if the sponsor is not on this event
     */
    @Override
    public EventSponsor uploadLogo(Actor actor, long eventId, long sponsorId, MultipartFile file) {
        // Decoding and scaling can take seconds: do it before the sponsor is loaded
        byte[] normalised = SponsorLogos.normalise(file);
        EventSponsor sponsor = ofEvent(eventId, sponsorId);
        sponsor.setLogoUrl(storage.upload(
                "sponsors/" + sponsorId + "-" + clock.millis() + ".png", normalised));
        repository.save(sponsor);
        audit.entry(actor, "EVENT_SPONSOR_LOGO_CHANGED").entity("event_sponsor", sponsorId).event(eventId)
                .summary("Replaced the logo of the sponsor " + sponsor.getName()).record();
        return sponsor;
    }

    private EventSponsor ofEvent(long eventId, long sponsorId) {
        EventSponsor sponsor = repository.getOrThrow(sponsorId);
        if (!sponsor.getEventId().equals(eventId)) {
            // Same answer as a missing sponsor, so the id of another event's sponsor is not confirmed
            throw new EntityNotFoundException("Event sponsor not found: " + sponsorId);
        }
        return sponsor;
    }
}
