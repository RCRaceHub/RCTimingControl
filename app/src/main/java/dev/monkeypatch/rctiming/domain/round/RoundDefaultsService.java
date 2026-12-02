package dev.monkeypatch.rctiming.domain.round;

import dev.monkeypatch.rctiming.domain.event.EventRepository;
import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatService;
import dev.monkeypatch.rctiming.domain.format.ShikabaneConfig;
import dev.monkeypatch.rctiming.domain.round.dto.RoundGenerationRequest;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Works out the settings the round generator should start from for an event, so a client does not have to read every
 * class's format and apply the rules itself. The suggestion is only a starting point: the official can change every
 * number, and generating still checks them. Called by {@code EventController} on a request thread; reads only, on the
 * read pool.
 */
@Service
public class RoundDefaultsService {

    /** Practice rounds a new run order starts with. */
    public static final int DEFAULT_PRACTICE_ROUNDS = 2;
    /** Qualifying rounds when no class's format asks for any. */
    public static final int DEFAULT_QUALIFYING_ROUNDS = 3;
    /** The most cars in a heat a new run order starts with. */
    public static final int DEFAULT_MAX_CARS_PER_HEAT = 10;
    /** The number of finals when the class's format does not say. */
    public static final int DEFAULT_FINALS = 2;
    /** The most qualifying rounds the generator accepts. */
    private static final int MAX_QUALIFYING_ROUNDS = 10;
    /** The most finals the generator accepts. */
    private static final int MAX_FINALS = 26;

    /** What one class starts with: its finals and the pause between driver calls in a stagger start. */
    public record ClassDefaults(Long eventClassId, int finalsCount, int staggerSeconds) {
    }

    /** The suggested settings for the whole event. */
    public record RoundDefaults(int practiceRounds, int qualifyingRounds, int maxCarsPerHeat, int minCarsPerHeat,
                                List<ClassDefaults> classes) {
    }

    private final EventRepository events;
    private final EventClassRepository eventClasses;
    private final RaceFormatService raceFormats;

    public RoundDefaultsService(EventRepository events, EventClassRepository eventClasses,
                                RaceFormatService raceFormats) {
        this.events = events;
        this.eventClasses = eventClasses;
        this.raceFormats = raceFormats;
    }

    /**
     * The settings to start the generator from. The qualifying rounds are the most any class's format asks for (its
     * qualifying heats, 1 to 10), else {@value #DEFAULT_QUALIFYING_ROUNDS}; each class's finals come from its format
     * (points finals count or Shikabane mains), else {@value #DEFAULT_FINALS}.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if there is no such event (HTTP 404)
     */
    @ReadTransaction
    public RoundDefaults forEvent(Long eventId) {
        events.requireExists(eventId);
        List<EventClass> classes = eventClasses.findByEventId(eventId);
        int rounds = classes.stream()
                .map(c -> qualifyingHeats(raceFormats.getEffectiveConfig(c)))
                .flatMap(Optional::stream)
                .max(Integer::compare)
                .orElse(DEFAULT_QUALIFYING_ROUNDS);
        List<ClassDefaults> perClass = classes.stream()
                .map(c -> new ClassDefaults(c.getId(), finals(c.getConfigSnapshot() == null ? null
                        : raceFormats.getEffectiveConfig(c)), raceFormats.staggerIntervalSeconds(c)))
                .toList();
        return new RoundDefaults(DEFAULT_PRACTICE_ROUNDS, rounds, DEFAULT_MAX_CARS_PER_HEAT,
                RoundGenerationRequest.DEFAULT_MIN_CARS_PER_HEAT, perClass);
    }

    private static Optional<Integer> qualifyingHeats(RaceFormatConfig config) {
        int heats = switch (config) {
            case BumpUpConfig b -> b.qualifyingHeats();
            case PointsFinalsConfig p -> p.qualifyingHeats();
            default -> 0;
        };
        return heats >= 1 ? Optional.of(Math.min(heats, MAX_QUALIFYING_ROUNDS)) : Optional.empty();
    }

    private static int finals(RaceFormatConfig config) {
        int count = switch (config) {
            case PointsFinalsConfig p -> p.finalsCount();
            case ShikabaneConfig s -> s.mains();
            case null, default -> 0;
        };
        return count >= 1 ? Math.min(count, MAX_FINALS) : DEFAULT_FINALS;
    }
}
