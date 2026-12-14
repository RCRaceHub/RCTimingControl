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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and saves the experimental feature switches (#886). With every switch off RCTC behaves exactly as it did
 * before the experiments, so a missing or unreadable saved document means off: it is logged and the defaults are
 * used, so the app always opens. Read from request threads (the menu asks for it) and by features that gate on a
 * switch (autoRunAsk, rotateHeats, firstsTieBreak and busyTrack today; see {@link ExperimentalFeatures}); saving runs in one write transaction with its audit row.
 */
@Service
public class ExperimentalSettingsService {

    private static final Logger log = LoggerFactory.getLogger(ExperimentalSettingsService.class);

    private final ExperimentalSettingsRepository repository;
    private final ExperimentalFeatures features;
    private final AuditService audit;
    private final ObjectMapper json;
    private final Clock clock;

    @Autowired
    public ExperimentalSettingsService(ExperimentalSettingsRepository repository, ExperimentalFeatures features,
                                       AuditService audit, ObjectMapper json) {
        this(repository, features, audit, json, Clock.systemUTC());
    }

    ExperimentalSettingsService(ExperimentalSettingsRepository repository, ExperimentalFeatures features,
                                AuditService audit, ObjectMapper json, Clock clock) {
        this.repository = repository;
        this.features = features;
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

    /** Whether the feature with this key is on. Features that gate on a switch call this. */
    public boolean isOn(String key) {
        return get().isOn(key);
    }

    /**
     * Saves the switches and returns what was saved. Keys that name no feature in test are dropped, so a stale
     * switch of a feature that has become normal cannot linger. Audited, with each feature that changed named in
     * the summary.
     */
    @Transactional
    public ExperimentalSettings save(Actor actor, Map<String, Boolean> requested) {
        ExperimentalSettings before = get();
        Map<String, Boolean> kept = new LinkedHashMap<>();
        List<String> changed = new ArrayList<>();
        for (ExperimentalFeature feature : features.all()) {
            boolean on = Boolean.TRUE.equals(requested.get(feature.key()));
            kept.put(feature.key(), on);
            if (on != before.isOn(feature.key())) {
                changed.add(feature.label() + (on ? " on" : " off"));
            }
        }
        ExperimentalSettings settings = new ExperimentalSettings(kept);
        repository.save(json.writeValueAsString(settings), clock.instant());
        audit.entry(actor, "EXPERIMENTAL_SETTINGS_SAVED")
                .summary("Saved the experimental features: " + (changed.isEmpty() ? "no change" : String.join(", ", changed)))
                .record();
        return settings;
    }

    /** The features in test, for the page that lists them. */
    public List<ExperimentalFeature> features() {
        return features.all();
    }
}
