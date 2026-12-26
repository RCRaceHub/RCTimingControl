package dev.monkeypatch.rctiming.domain.transponder;

import dev.monkeypatch.rctiming.domain.entry.Entry;
import dev.monkeypatch.rctiming.domain.entry.EntryAuditLog;
import dev.monkeypatch.rctiming.domain.entry.EntryAuditLogRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryRepository;
import dev.monkeypatch.rctiming.domain.entry.EntryStatus;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.race.RaceRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Swaps one of an entry's transponders on the day (L11). Every change is written to the entry audit log as
 * TRANSPONDER_SWAP. Lap timing looks transponders up on each passing, so the new number
 * counts from the next passing; for the same reason an official cannot change one while the entry's race is under
 * way (#860).
 */
@Service
public class TransponderSwapService {

    public static final String AUDIT_ACTION = "TRANSPONDER_SWAP";

    private final EventRepository eventRepository;
    private final EntryRepository entryRepository;
    private final EntryAuditLogRepository auditLogRepository;
    private final RaceRepository raceRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public TransponderSwapService(EventRepository eventRepository,
                                  EntryRepository entryRepository,
                                  EntryAuditLogRepository auditLogRepository,
                                  RaceRepository raceRepository,
                                  ObjectMapper objectMapper) {
        this(eventRepository, entryRepository, auditLogRepository, raceRepository, objectMapper, Clock.systemUTC());
    }

    TransponderSwapService(EventRepository eventRepository,
                           EntryRepository entryRepository,
                           EntryAuditLogRepository auditLogRepository,
                           RaceRepository raceRepository,
                           ObjectMapper objectMapper,
                           Clock clock) {
        this.eventRepository = eventRepository;
        this.entryRepository = entryRepository;
        this.auditLogRepository = auditLogRepository;
        this.raceRepository = raceRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Swaps run one at a time, since write transactions share the single write connection, so two
     * officials cannot both give the same free number to different competitors.
     *
     * <p>Refusals come back as a {@link SwapResult} rather than an exception, and nothing is saved for them. The
     * number is refused if another competitor's active entry in the event holds it; one competitor may share a number
     * between their own entries. Swapping to the number the entry already has succeeds without changing anything.
     * Any other change is refused while the entry is in a running or stopped race.
     *
     * @param newNumber the new number; blank removes a secondary, third or fourth transponder
     */
    @Transactional
    public SwapResult swap(long eventId, long entryId, TransponderSlot slot, String newNumber, long actingUserId) {
        return change(eventId, entryId, slot, null, newNumber, actingUserId, false);
    }

    /**
     * As {@link #swap}, for the number at a place in the entry's list of numbers, counting from 1 (the primary) and
     * skipping empty slots, as the swap screen lists them (#1177). A place after the last adds a number. The first
     * four slots are changed as their named slots and a fifth or later as {@link TransponderSlot#ADDITIONAL} at that
     * slot, so the audit rows and the re-import's keep rules see the same slots as before.
     *
     * @param position          the 1-based place among the entry's numbers
     * @param expectedOldNumber the number the caller saw at that place, or null to skip the check; a different one
     *                          answers {@link SwapResult.NoSuchPosition}, so a screen that is out of date cannot
     *                          change another number
     */
    @Transactional
    public SwapResult swapAt(long eventId, long entryId, int position, String expectedOldNumber, String newNumber,
                             long actingUserId) {
        Entry entry = entryRepository.findByIdForUpdate(entryId).orElse(null);
        if (entry == null || !Objects.equals(entry.getEventId(), eventId)) {
            return new SwapResult.EntryNotFound();
        }
        List<Integer> used = new ArrayList<>();
        for (int i = 0; i < entry.slots().size(); i++) {
            if (entry.slot(i) != null) {
                used.add(i);
            }
        }
        if (position > used.size() + 1) {
            return new SwapResult.NoSuchPosition();
        }
        if (position == used.size() + 1) {
            // one past the last adds a number after the others
            return change(eventId, entryId, TransponderSlot.ADDITIONAL, null, newNumber, actingUserId, false);
        }
        int slotIndex = used.get(position - 1);
        if (expectedOldNumber != null && !expectedOldNumber.equals(entry.slot(slotIndex))) {
            return new SwapResult.NoSuchPosition(); // the list changed since the caller read it
        }
        return slotIndex < NAMED_SLOTS.length
                ? change(eventId, entryId, NAMED_SLOTS[slotIndex], null, newNumber, actingUserId, false)
                : change(eventId, entryId, TransponderSlot.ADDITIONAL, slotIndex + 1, newNumber, actingUserId, false);
    }

    /**
     * Saves a number just linked to an entry during its race, otherwise as {@link #swap}. Only for
     * {@code TransponderLinkService}, which links a number only to an entry that live timing has not seen pass in
     * that race. It does not check for a race under way, so it also would not see passings in another stopped race,
     * or ones from before a restart of the app.
     */
    @Transactional
    public SwapResult saveLinkedNumber(long eventId, long entryId, TransponderSlot slot, String number,
                                       long actingUserId) {
        return change(eventId, entryId, slot, null, number, actingUserId, true);
    }

    private SwapResult change(long eventId, long entryId, TransponderSlot slot, Integer position, String newNumber,
                              long actingUserId, boolean duringRace) {
        if (eventRepository.findByIdForUpdate(eventId).isEmpty()) {
            return new SwapResult.EntryNotFound();
        }
        Entry entry = entryRepository.findByIdForUpdate(entryId).orElse(null);
        if (entry == null || !Objects.equals(entry.getEventId(), eventId)) {
            return new SwapResult.EntryNotFound();
        }
        if (entry.getStatus() == EntryStatus.WITHDRAWN) {
            return new SwapResult.EntryWithdrawn();
        }

        String normalized = newNumber == null || newNumber.isBlank() ? null : newNumber.trim();
        if (normalized == null && slot == TransponderSlot.PRIMARY) {
            return new SwapResult.PrimaryRequired();
        }
        if (normalized == null && slot == TransponderSlot.ADDITIONAL && position == null) {
            return new SwapResult.Success(entry, slot, null, null);
        }

        String oldNumber = slot == TransponderSlot.ADDITIONAL && position != null
                ? entry.slot(position - 1) : numberIn(entry, slot);
        if (Objects.equals(oldNumber, normalized)) {
            return new SwapResult.Success(entry, slot, oldNumber, normalized);
        }
        if (!duringRace && raceRepository.isEntryInRaceUnderWay(entryId)) {
            return new SwapResult.RaceUnderWay();
        }

        if (normalized != null) {
            // Every slot but the one being changed, however far down the list
            int changing = slot == TransponderSlot.ADDITIONAL ? (position == null ? -1 : position - 1) : slot.ordinal();
            for (int i = 0; i < entry.slots().size(); i++) {
                if (i != changing && normalized.equals(entry.slot(i))) {
                    return new SwapResult.SameAsOtherSlot();
                }
            }
            if (heldByAnotherCompetitor(entry, normalized)) {
                return new SwapResult.TransponderAlreadyAssigned();
            }
        }

        // Swapping to the number the imported file has settles a difference an import flagged (#50)
        if (slot == TransponderSlot.PRIMARY) {
            entry.setTransponderNumberSnapshot(normalized);
            if (Objects.equals(normalized, entry.getImportedTransponderNumber())) {
                entry.setImportedTransponderNumber(null);
            }
        } else if (slot == TransponderSlot.SECONDARY) {
            entry.setSecondaryTransponderNumber(normalized);
            if (Objects.equals(normalized, entry.getImportedSecondaryTransponderNumber())) {
                entry.setImportedSecondaryTransponderNumber(null);
            }
        } else if (slot == TransponderSlot.THIRD) {
            entry.setThirdTransponderNumber(normalized);
        } else if (slot == TransponderSlot.FOURTH) {
            entry.setFourthTransponderNumber(normalized);
        } else if (position != null) {
            entry.setSlot(position - 1, normalized);
        } else {
            List<String> all = new ArrayList<>(entry.slots());
            all.add(normalized);
            entry.setSlots(all);
        }
        Instant now = clock.instant();
        entryRepository.save(entry);
        writeAudit(entry.getId(), actingUserId, slot, oldNumber, normalized, now);
        return new SwapResult.Success(entry, slot, oldNumber, normalized);
    }

    /**
     * The slots of each of the event's entries that have been swapped on the day, by entry id. A re-import keeps
     * these numbers (#50).
     */
    @ReadTransaction
    public Map<Long, Set<TransponderSlot>> swappedSlots(long eventId) {
        Map<Long, Set<TransponderSlot>> slots = new HashMap<>();
        for (EntryAuditLog log : auditLogRepository.findByEventIdAndAction(eventId, AUDIT_ACTION)) {
            slotOf(log).ifPresent(slot ->
                    slots.computeIfAbsent(log.getEntryId(), id -> EnumSet.noneOf(TransponderSlot.class)).add(slot));
        }
        return slots;
    }

    private Optional<TransponderSlot> slotOf(EntryAuditLog log) {
        String snapshot = log.getAfterSnapshot() != null ? log.getAfterSnapshot() : log.getBeforeSnapshot();
        if (snapshot == null) {
            return Optional.empty();
        }
        try {
            String slot = objectMapper.readTree(snapshot).path("slot").asString(null);
            return slot == null ? Optional.empty() : Optional.of(TransponderSlot.valueOf(slot));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * A competitor racing two classes may share one transponder across their entries, so only
     * another competitor's live entry in the same event blocks the number.
     */
    private boolean heldByAnotherCompetitor(Entry entry, String number) {
        return entryRepository.findByEventId(entry.getEventId()).stream()
                .filter(other -> !other.getId().equals(entry.getId()))
                .filter(other -> other.getStatus() != EntryStatus.WITHDRAWN)
                .filter(other -> !Objects.equals(other.getCompetitorId(), entry.getCompetitorId()))
                .anyMatch(other -> other.hasTransponder(number));
    }

    private static final TransponderSlot[] NAMED_SLOTS = {TransponderSlot.PRIMARY, TransponderSlot.SECONDARY,
            TransponderSlot.THIRD, TransponderSlot.FOURTH};

    private static String numberIn(Entry entry, TransponderSlot slot) {
        return switch (slot) {
            case PRIMARY -> entry.getTransponderNumberSnapshot();
            case SECONDARY -> entry.getSecondaryTransponderNumber();
            case THIRD -> entry.getThirdTransponderNumber();
            case FOURTH -> entry.getFourthTransponderNumber();
            case ADDITIONAL -> null;
        };
    }

    private void writeAudit(Long entryId, long actingUserId, TransponderSlot slot,
                            String oldNumber, String newNumber, Instant at) {
        auditLogRepository.save(EntryAuditLog.of(entryId, actingUserId, AUDIT_ACTION, null,
                json(slot, oldNumber), json(slot, newNumber), at));
    }

    private String json(TransponderSlot slot, String number) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("slot", slot.name());
        m.put("transponderNumber", number);
        return EntryAuditLog.snapshot(objectMapper, m);
    }
}
