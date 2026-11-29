package dev.monkeypatch.rctiming.experimental;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;

/**
 * Reads and saves the experimental feature switches (#886). With every switch off RCTC behaves exactly as it did
 * before the experiments, so a missing or unreadable saved document means off: it is logged and the defaults are
 * used, so the app always opens. Read from request threads (the menu asks for it) and by features that gate on a
 * switch; saving runs in one write transaction with its audit row.
 */
@Service
public class ExperimentalSettingsService {

    private static final Logger log = LoggerFactory.getLogger(ExperimentalSettingsService.class);

    private final ExperimentalSettingsRepository repository;
    private final AuditService audit;
    private final ObjectMapper json;
    private final Clock clock;

    @Autowired
    public ExperimentalSettingsService(ExperimentalSettingsRepository repository, AuditService audit,
                                       ObjectMapper json) {
        this(repository, audit, json, Clock.systemUTC());
    }

    ExperimentalSettingsService(ExperimentalSettingsRepository repository, AuditService audit, ObjectMapper json,
                                Clock clock) {
        this.repository = repository;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** The saved switches, or all off when none are saved or the saved ones cannot be read. */
    @ReadTransaction
    public ExperimentalSettings get() {
        return repository.find().map(this::parse).orElseGet(ExperimentalSettings::defaults);
    }

    private ExperimentalSettings parse(String text) {
        try {
            return json.readValue(text, ExperimentalSettings.class);
        } catch (JacksonException e) {
            log.warn("The saved experimental settings cannot be read; every experimental feature is off: {}",
                    e.getMessage());
            return ExperimentalSettings.defaults();
        }
    }

    /**
     * Replaces the switches with {@code settings} and returns what was saved. Audited, with each feature that
     * changed named in the summary.
     */
    @Transactional
    public ExperimentalSettings save(Actor actor, ExperimentalSettings settings) {
        ExperimentalSettings before = get();
        repository.save(json.writeValueAsString(settings), clock.instant());
        String state = settings.dayPlanner() ? "on" : "off";
        String changed = before.dayPlanner() == settings.dayPlanner() ? " (unchanged)" : "";
        audit.entry(actor, "EXPERIMENTAL_SETTINGS_SAVED")
                .summary("Saved the experimental features: day planner " + state + changed).record();
        return settings;
    }
}
