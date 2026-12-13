package dev.monkeypatch.rctiming.domain.format;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpan;
import dev.monkeypatch.rctiming.domain.dayplan.DaySpanRepository;
import dev.monkeypatch.rctiming.domain.race.Round;
import dev.monkeypatch.rctiming.domain.race.RoundType;
import dev.monkeypatch.rctiming.domain.scoring.RaceScoringConfig;
import dev.monkeypatch.rctiming.domain.scoring.ScoringKind;
import dev.monkeypatch.rctiming.domain.scoring.ScoringSystem;
import dev.monkeypatch.rctiming.domain.scoring.ScoringSystemRepository;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Race format templates, and the format a class actually races to. A class keeps its own snapshot of the
 * template it was given, so editing the template afterwards changes nothing already set up (FORMAT-06), and
 * an optional override patch is merged over that snapshot at read time (FORMAT-07).
 *
 * <p>The merge is one level deep: an override replaces a top-level field of the config, so it cannot change
 * part of a nested object. A key that is not a field of the config's type is not ignored either: the merge
 * fails, and every read of that class's format throws until the override is corrected.
 *
 * <p>The methods that only work on a class they are handed ({@code getEffectiveConfig}, {@code startType} and the
 * like) read no table, so they are {@code SUPPORTS}: they join a transaction if there is one and take none
 * otherwise, instead of taking the write connection the class-level {@code @Transactional} would. The template reads
 * use {@code @ReadTransaction}. The two overloads that take a {@link Round} look up the round's practice span, so
 * they do read one row when the round is a planned practice heat.
 */
@Service
@Transactional
public class RaceFormatService {

    static final int DEFAULT_STAGGER_INTERVAL_SECONDS = 1;

    private final RaceFormatTemplateRepository templateRepository;
    private final EventClassRepository eventClassRepository;
    private final ObjectMapper objectMapper;
    private final AuditService audit;
    private final ScoringSystemRepository scoringSystemRepository;
    private final DaySpanRepository daySpanRepository;

    public RaceFormatService(
            RaceFormatTemplateRepository templateRepository,
            EventClassRepository eventClassRepository,
            ObjectMapper objectMapper,
            AuditService audit,
            ScoringSystemRepository scoringSystemRepository,
            DaySpanRepository daySpanRepository) {
        this.templateRepository = templateRepository;
        this.eventClassRepository = eventClassRepository;
        this.objectMapper = objectMapper;
        this.audit = audit;
        this.scoringSystemRepository = scoringSystemRepository;
        this.daySpanRepository = daySpanRepository;
    }

    /**
     * Returns the effective config for an EventClass by merging configSnapshot
     * with configOverride. Override values win. If override is null or empty,
     * the snapshot is returned directly. It reads no table, so it joins a transaction if there is one and takes
     * none otherwise, which keeps public reads off the write connection.
     *
     * @throws IllegalStateException if the override does not fit the config's type
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public RaceFormatConfig getEffectiveConfig(EventClass eventClass) {
        Map<String, Object> override = eventClass.getConfigOverride();
        if (override == null || override.isEmpty()) {
            return eventClass.getConfigSnapshot();
        }

        try {
            // Serialize snapshot to map
            Map<String, Object> snapshotMap = objectMapper.convertValue(
                    eventClass.getConfigSnapshot(),
                    new TypeReference<Map<String, Object>>() {}
            );

            // Overlay override values (override wins)
            snapshotMap.putAll(override);

            // Deserialize merged map back to RaceFormatConfig
            return objectMapper.convertValue(snapshotMap, RaceFormatConfig.class);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new IllegalStateException("Failed to merge format config override", e);
        }
    }

    /**
     * The class's Shikabane format, if it races to one. A format whose override cannot be merged counts as not
     * Shikabane here; the error surfaces where the format is read for its own sake.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Optional<ShikabaneConfig> shikabaneConfig(EventClass eventClass) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return Optional.empty();
        }
        try {
            return getEffectiveConfig(eventClass) instanceof ShikabaneConfig s
                    ? Optional.of(s) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The laps a heat runs for when the class's format ends heats by lap count, else empty. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Optional<Integer> lapTarget(EventClass eventClass) {
        return shikabaneConfig(eventClass).map(ShikabaneConfig::heatLaps).filter(laps -> laps > 0);
    }

    /**
     * A race's length from its class's format, by round type: finals of a points-and-finals format have their own
     * length. Null when the class has no format or the format sets no length.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Long raceDurationMs(EventClass eventClass, RoundType roundType) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return null;
        }
        int minutes = switch (getEffectiveConfig(eventClass)) {
            case TimedRaceConfig timed -> timed.durationMinutes();
            case BumpUpConfig bumpUp -> bumpUp.heatDurationMinutes();
            case PointsFinalsConfig points -> roundType == RoundType.FINAL
                    ? points.finalDurationMinutes() : points.heatDurationMinutes();
            case ShikabaneConfig shikabane -> shikabane.heatLaps() > 0 ? 0 : shikabane.heatDurationMinutes();
        };
        return minutes > 0 ? minutes * 60_000L : null;
    }

    /**
     * A race's length in this round: the practice span's own heat length when the day plan set one, else the class's
     * format by round type as {@link #raceDurationMs(EventClass, RoundType)} says. Null when neither sets a length.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Long raceDurationMs(EventClass eventClass, Round round) {
        Integer minutes = practiceSpan(round).map(DaySpan::getHeatMinutes).orElse(null);
        if (minutes != null) {
            return minutes * 60_000L;
        }
        return raceDurationMs(eventClass, round.getType());
    }

    /**
     * How a race starts in this round: the practice span's own start when the day plan set one, else the class's
     * format by round type as {@link #startType(EventClass, RoundType)} says.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public StartType startType(EventClass eventClass, Round round) {
        StartType own = practiceSpan(round).map(DaySpan::getStartType).orElse(null);
        return own != null ? own : startType(eventClass, round.getType());
    }

    /** The day plan span of a practice round, if it has one: only practice spans set their own length and start. */
    private Optional<DaySpan> practiceSpan(Round round) {
        if (round == null || round.getDaySpanId() == null || round.getType() != RoundType.PRACTICE) {
            return Optional.empty();
        }
        return daySpanRepository.findById(round.getDaySpanId());
    }

    /** The class's format when it is a Points Finals one, else empty. */
    private Optional<PointsFinalsConfig> pointsFinals(EventClass eventClass) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return Optional.empty();
        }
        return Optional.of(getEffectiveConfig(eventClass))
                .filter(PointsFinalsConfig.class::isInstance).map(PointsFinalsConfig.class::cast);
    }

    /** The most legs an A final can have, so a mistyped setting cannot generate a pile of races. */
    private static final int MAX_FINAL_LEGS = 10;

    /**
     * How many races the class's A final is run in: 1 unless its Points Finals or Bump Up format sets more, up to 10.
     * On a Bump Up format the lower finals run once and the later legs copy the A grid once the bump-ups are in.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public int finalLegs(EventClass eventClass) {
        return legSetting(eventClass, PointsFinalsConfig::finalLegs, BumpUpConfig::finalLegs)
                .map(legs -> Math.min(MAX_FINAL_LEGS, Math.max(1, legs))).orElse(1);
    }

    /** A setting the Points Finals and Bump Up formats both carry, read from whichever the class has. */
    private <T> Optional<T> legSetting(EventClass eventClass, java.util.function.Function<PointsFinalsConfig, T> points,
                                       java.util.function.Function<BumpUpConfig, T> bump) {
        Optional<T> fromPoints = pointsFinals(eventClass).map(points);
        return fromPoints.isPresent() ? fromPoints : bumpUp(eventClass).map(bump);
    }

    /** How many of a driver's A final legs count, 0 for all of them. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public int legsCounted(EventClass eventClass) {
        return legSetting(eventClass, PointsFinalsConfig::legsCounted, BumpUpConfig::legsCounted)
                .map(n -> Math.max(0, n)).orElse(0);
    }

    /** Whether the winner of each A final leg scores 0 rather than 1 (ROAR), for the class's Points Finals format. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean winnerScoresZeroInLegs(EventClass eventClass) {
        return legSetting(eventClass, PointsFinalsConfig::winnerScoresZeroInLegs, BumpUpConfig::winnerScoresZeroInLegs)
                .orElse(false);
    }

    /** Whether a driver who wins the first two A final legs sits out the third, for the class's format (ROAR). */
    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean doubleWinnerSitsOut(EventClass eventClass) {
        return legSetting(eventClass, PointsFinalsConfig::doubleWinnerSitsOut, BumpUpConfig::doubleWinnerSitsOut)
                .orElse(false);
    }

    /** Whether a tie on A final leg points goes to the better place in the last leg, for the class's format (Reedy). */
    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean lastLegBreaksTies(EventClass eventClass) {
        return legSetting(eventClass, PointsFinalsConfig::lastLegBreaksTies, BumpUpConfig::lastLegBreaksTies)
                .orElse(false);
    }

    /**
     * Whether the class's format is heats only: no finals are made for it and the day plan needs no finals span for it
     * (#955). A format that cannot be read counts as not. Joins the caller's transaction if there is one.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean heatsOnly(EventClass eventClass) {
        try {
            RaceFormatConfig config = getEffectiveConfig(eventClass);
            return config != null && config.heatsOnly();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /** The most finals (A to Z) a class can have, the letters a final can be named by. */
    private static final int MAX_FINALS = 26;

    /** The most rounds of finals a class can have, so a mistyped setting cannot generate a pile of races. */
    static final int MAX_FINALS_ROUNDS = 10;

    /** How many times the class's finals are run: 1 unless its Bump Up format sets more, up to 10. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public int finalsRounds(EventClass eventClass) {
        return bumpUp(eventClass).map(c -> Math.min(MAX_FINALS_ROUNDS, Math.max(1, c.finalsRounds()))).orElse(1);
    }

    /** How many of a driver's rounds of finals count, 0 for all of them. */
    @Transactional(propagation = Propagation.SUPPORTS)
    public int finalsRoundsCounted(EventClass eventClass) {
        return bumpUp(eventClass).map(c -> Math.max(0, c.finalsRoundsCounted())).orElse(0);
    }

    /** The class's format when it is a Bump Up one, else empty. */
    private Optional<BumpUpConfig> bumpUp(EventClass eventClass) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return Optional.empty();
        }
        return Optional.of(getEffectiveConfig(eventClass))
                .filter(BumpUpConfig.class::isInstance).map(BumpUpConfig.class::cast);
    }

    /**
     * The longest a race of this class may run, in milliseconds, when its format sets a maximum race window; empty
     * for no limit (the format has none, or the class has no readable format).
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public Optional<Long> maxRaceWindowMs(EventClass eventClass) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return Optional.empty();
        }
        return pointsFinals(eventClass)
                .map(PointsFinalsConfig::maxRaceWindowSeconds)
                .filter(seconds -> seconds > 0)
                .map(seconds -> seconds * 1000L);
    }

    /**
     * How a race in this class starts, from its format by round type: heats and practice take the qualifying start
     * and finals the finals start. A timed or Shikabane format uses its finals start when set and its start
     * otherwise. With no format, or none set in it, heats are staggered and finals start on the grid, as rounds
     * were generated before the format was read (#142).
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public StartType startType(EventClass eventClass, RoundType roundType) {
        boolean isFinal = roundType == RoundType.FINAL;
        StartType fromFormat = eventClass == null || eventClass.getConfigSnapshot() == null ? null
                : switch (getEffectiveConfig(eventClass)) {
                    case TimedRaceConfig timed -> isFinal && timed.finalsStartType() != null
                            ? timed.finalsStartType() : timed.startType();
                    case BumpUpConfig bumpUp -> isFinal ? bumpUp.finalsStartType() : bumpUp.qualifyingStartType();
                    case PointsFinalsConfig points -> isFinal ? points.finalsStartType() : points.qualifyingStartType();
                    case ShikabaneConfig shikabane -> isFinal && shikabane.finalsStartType() != null
                            ? shikabane.finalsStartType() : shikabane.startType();
                };
        if (fromFormat != null) {
            return fromFormat;
        }
        return isFinal ? StartType.GRID : StartType.STAGGER;
    }

    /**
     * The seconds between driver calls in a stagger start, from the class's format. One second when the class has
     * no format or the format sets none (FORMAT-11).
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public int staggerIntervalSeconds(EventClass eventClass) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return DEFAULT_STAGGER_INTERVAL_SECONDS;
        }
        int seconds = switch (getEffectiveConfig(eventClass)) {
            case TimedRaceConfig timed -> timed.staggerIntervalSeconds();
            case BumpUpConfig bumpUp -> bumpUp.staggerIntervalSeconds();
            case PointsFinalsConfig points -> points.staggerIntervalSeconds();
            case ShikabaneConfig shikabane -> shikabane.staggerIntervalSeconds();
        };
        return seconds > 0 ? seconds : DEFAULT_STAGGER_INTERVAL_SECONDS;
    }

    /**
     * The class's rule for a car that crosses the line before its turn in a stagger start (#1038), from its format.
     * {@link JumpStartRule#LOSE_EARLY_LAP} when the class has no format.
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    public JumpStartRule jumpStartRule(EventClass eventClass) {
        if (eventClass == null || eventClass.getConfigSnapshot() == null) {
            return JumpStartRule.LOSE_EARLY_LAP;
        }
        return JumpStartRule.orDefault(getEffectiveConfig(eventClass).jumpStartRule());
    }

    /**
     * Creates a new EventClass with a deep copy of the template's config as the
     * configSnapshot. The template reference is stored for audit purposes (FORMAT-06).
     * Template edits do not affect the snapshot after assignment.
     */
    public EventClass assignTemplateToEventClass(RaceFormatTemplate template) {
        // Deep copy: serialize then deserialize to break the reference. A format set from a scoring system takes the
        // system's values as they are now, so the class is scored as the system says on the day it was added.
        RaceFormatConfig snapshot = objectMapper.convertValue(
                resolveScoring(template.getConfig(), false),
                RaceFormatConfig.class
        );

        EventClass eventClass = new EventClass();
        eventClass.setConfigSnapshot(snapshot);
        eventClass.setTemplateId(template.getId());
        return eventClass;
    }

    /**
     * A Points Finals config set from a race scoring system, with that system's values copied over the config's own
     * scoring options; any other config, or one with no system, comes back as it is. Called when a template is saved
     * (strict) and when it is given to an event class (not strict). It runs inside its caller's write transaction.
     *
     * @param strict whether a system that is missing or not a race system is refused; when not strict the config's
     *               own values are kept, so a system deleted since the template was saved cannot block adding a class
     * @throws IllegalArgumentException (400) in strict mode when the id is not a race scoring system
     */
    RaceFormatConfig resolveScoring(RaceFormatConfig config, boolean strict) {
        Long systemId = scoringSystemId(config);
        if (systemId == null) {
            return config;
        }
        ScoringSystem system = scoringSystemRepository.findById(systemId).orElse(null);
        if (system == null || system.getKind() != ScoringKind.RACE) {
            if (strict) {
                throw new IllegalArgumentException("Scoring system " + systemId + " is not a race scoring system");
            }
            return config;
        }
        RaceScoringConfig r = (RaceScoringConfig) system.getConfig();
        return switch (config) {
            case PointsFinalsConfig p -> p.withScoring(r, systemId);
            case BumpUpConfig b -> b.withScoring(r, systemId);
            default -> config;
        };
    }

    /** The scoring system a Points Finals or Bump Up config was set from, or null. */
    private static Long scoringSystemId(RaceFormatConfig config) {
        return switch (config) {
            case PointsFinalsConfig p -> p.scoringSystemId();
            case BumpUpConfig b -> b.scoringSystemId();
            default -> null;
        };
    }

    /** Whether any format template is set from this scoring system, so it cannot be deleted. */
    @ReadTransaction
    public boolean isScoringSystemInUse(Long scoringSystemId) {
        return templateRepository.findAll().stream().anyMatch(t ->
                scoringSystemId.equals(scoringSystemId(t.getConfig())));
    }

    /** Every format template. */
    @ReadTransaction
    public List<RaceFormatTemplate> findAll() {
        return templateRepository.findAll();
    }

    /** A format template; a 404 if there is none. */
    @ReadTransaction
    public RaceFormatTemplate findById(Long id) {
        return templateRepository.getOrThrow(id);
    }

    /** Adds a template and records {@code FORMAT_CREATED}. */
    public RaceFormatTemplate create(Actor actor, String name, RaceFormatConfig config) {
        return create(actor, "FORMAT_CREATED", "Added the race format ", name, config);
    }

    private RaceFormatTemplate create(Actor actor, String action, String summary, String name,
                                      RaceFormatConfig config) {
        RaceFormatTemplate template = new RaceFormatTemplate();
        requireValid(config);
        template.setName(name);
        template.setConfig(resolveScoring(config, true));
        RaceFormatTemplate saved = templateRepository.save(template);
        audit.entry(actor, action).entity("race_format", saved.getId())
                .summary(summary + saved.getName())
                .after(values(saved)).record();
        return saved;
    }

    /**
     * Refuses a format whose rounds of finals are out of range, so what is saved is what runs.
     *
     * @throws IllegalArgumentException (400) when a number is out of range (see {@link RaceFormatLimits}), or when a
     *                                  Bump Up format asks for fewer than 0 or more than
     *                                  {@value #MAX_FINALS_ROUNDS} rounds of finals, or counts more rounds than it runs
     */
    void requireValid(RaceFormatConfig config) {
        RaceFormatLimits.check(config);
        if (config instanceof PointsFinalsConfig p && (p.finalsCount() < 1 || p.finalsCount() > MAX_FINALS)) {
            throw new IllegalArgumentException("The number of finals must be from 1 to " + MAX_FINALS);
        }
        if (!(config instanceof BumpUpConfig c)) {
            return;
        }
        if (c.finalsRounds() < 0 || c.finalsRounds() > MAX_FINALS_ROUNDS) {
            throw new IllegalArgumentException("Rounds of finals must be from 1 to " + MAX_FINALS_ROUNDS);
        }
        if (c.finalsRoundsCounted() < 0 || c.finalsRoundsCounted() > Math.max(1, c.finalsRounds())) {
            throw new IllegalArgumentException("Rounds counted must be from 0 (all) to the number of rounds of finals");
        }
        if (c.finalLegs() < 0 || c.finalLegs() > MAX_FINAL_LEGS) {
            throw new IllegalArgumentException("A final legs must be from 1 to " + MAX_FINAL_LEGS);
        }
        if (c.legsCounted() < 0 || c.legsCounted() > Math.max(1, c.finalLegs())) {
            throw new IllegalArgumentException("Legs counted must be from 0 (all) to the number of A final legs");
        }
        if (c.finalLegs() > 1 && c.finalsRounds() > 1) {
            throw new IllegalArgumentException("Run the A final in legs or run rounds of finals, not both");
        }
    }

    /**
     * Checks a format that does not come from a template, such as a day plan group's rules, the way a template is
     * checked on save, and returns it with any scoring system's options filled in.
     *
     * @throws IllegalArgumentException (400) when the rounds of finals are out of range or the scoring system is not a
     *                                  race scoring system
     */
    public RaceFormatConfig checked(RaceFormatConfig config) {
        requireValid(config);
        return resolveScoring(config, true);
    }

    /** Changes a template. Events that already use it keep their own snapshot (FORMAT-06). */
    public RaceFormatTemplate update(Actor actor, Long id, String name, RaceFormatConfig config) {
        requireValid(config);
        RaceFormatTemplate template = findById(id);
        Map<String, Object> before = values(template);
        template.setName(name);
        template.setConfig(resolveScoring(config, true));
        RaceFormatTemplate saved = templateRepository.save(template);
        audit.entry(actor, "FORMAT_UPDATED").entity("race_format", id)
                .summary("Changed the race format " + saved.getName())
                .before(before).after(values(saved)).record();
        return saved;
    }

    /**
     * Removes a template and records {@code FORMAT_DELETED}. Event classes that were given it keep their snapshot, and
     * lose the template reference.
     */
    public void delete(Actor actor, Long id) {
        RaceFormatTemplate template = findById(id);
        Map<String, Object> before = values(template);
        templateRepository.deleteById(id);
        audit.entry(actor, "FORMAT_DELETED").entity("race_format", id)
                .summary("Removed the race format " + template.getName())
                .before(before).record();
    }

    private static Map<String, Object> values(RaceFormatTemplate t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", t.getName());
        m.put("config", t.getConfig());
        return m;
    }

    /**
     * A template's config, for {@link RaceFormatCodec} to write out (FORMAT-14). A scoring system id is a row number in
     * this club's database, so it is left out of the file; the scoring options in it are already the system's values.
     */
    public RaceFormatConfig exportConfig(Long id) {
        RaceFormatConfig config = findById(id).getConfig();
        return switch (config) {
            case PointsFinalsConfig p when p.scoringSystemId() != null -> p.withScoring(null, null);
            case BumpUpConfig b when b.scoringSystemId() != null -> b.withScoring(null, null);
            default -> config;
        };
    }

    /** Adds a template from an imported config and records {@code FORMAT_IMPORTED} (FORMAT-14). */
    public RaceFormatTemplate importConfig(Actor actor, String name, RaceFormatConfig config) {
        return create(actor, "FORMAT_IMPORTED", "Imported the race format ", name, config);
    }
}
