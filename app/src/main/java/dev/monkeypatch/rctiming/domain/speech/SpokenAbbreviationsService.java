package dev.monkeypatch.rctiming.domain.speech;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations;
import dev.monkeypatch.rctiming.domain.competitor.SpokenAbbreviations.Entry;
import dev.monkeypatch.rctiming.persistence.AfterCommit;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps the club's spoken abbreviations (AUDIO-29): reads and saves the list, and hands it to
 * {@link SpokenAbbreviations}, which every spoken line passes through. With nothing saved, or a saved list that cannot
 * be read, the built-in list applies, so announcements never fail on it. Read from request threads; saving runs in
 * one write transaction with its audit row, and the live list changes after the commit.
 */
@Service
public class SpokenAbbreviationsService {

    private static final Logger log = LoggerFactory.getLogger(SpokenAbbreviationsService.class);
    private static final TypeReference<List<Entry>> ENTRIES = new TypeReference<>() { };

    /** Longest written or spoken text kept, so one entry cannot be a paragraph. */
    static final int MAX_LENGTH = 60;
    /** Most entries kept. */
    static final int MAX_ENTRIES = 200;

    private final SpokenAbbreviationsRepository repository;
    private final AuditService audit;
    private final ObjectMapper json;
    private final Clock clock;

    @Autowired
    public SpokenAbbreviationsService(SpokenAbbreviationsRepository repository, AuditService audit,
                                      ObjectMapper json) {
        this(repository, audit, json, Clock.systemUTC());
    }

    SpokenAbbreviationsService(SpokenAbbreviationsRepository repository, AuditService audit, ObjectMapper json,
                               Clock clock) {
        this.repository = repository;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** Puts the saved list in use once the app is up; runs on the startup thread. */
    @EventListener(ApplicationReadyEvent.class)
    public void load() { // not through the proxy, so no read transaction; fine at start-up
        SpokenAbbreviations.use(list());
    }

    /** The club's list, or the built-in one when none is saved or the saved one cannot be read. */
    @ReadTransaction
    public List<Entry> list() {
        return repository.find().map(this::parse).orElse(SpokenAbbreviations.DEFAULTS);
    }

    private List<Entry> parse(String text) {
        try {
            List<Entry> read = json.readValue(text, ENTRIES);
            return read == null ? SpokenAbbreviations.DEFAULTS : read;
        } catch (JacksonException e) {
            log.warn("The saved spoken abbreviations cannot be read; the built-in list is used: {}", e.getMessage());
            return SpokenAbbreviations.DEFAULTS;
        }
    }

    /**
     * Saves the list. Blank rows are dropped and a written form given twice (ignoring case) keeps its first row.
     *
     * @throws IllegalArgumentException (HTTP 400) if an entry is null, a spoken text holds a written form, a text is longer than {@value #MAX_LENGTH} characters, a spoken
     *                                  text is blank, or there are more than {@value #MAX_ENTRIES} entries
     */
    @Transactional
    public List<Entry> save(Actor actor, List<Entry> requested) {
        List<Entry> kept = clean(requested);
        repository.save(json.writeValueAsString(kept), clock.instant());
        audit.entry(actor, "SPOKEN_ABBREVIATIONS_SAVED")
                .summary("Saved the spoken abbreviations: " + kept.size() + " entries")
                .record();
        AfterCommit.run(() -> SpokenAbbreviations.use(kept));
        return kept;
    }

    /** Goes back to the built-in list. */
    @Transactional
    public List<Entry> reset(Actor actor) {
        repository.delete();
        audit.entry(actor, "SPOKEN_ABBREVIATIONS_RESET")
                .summary("Restored the built-in spoken abbreviations")
                .record();
        AfterCommit.run(() -> SpokenAbbreviations.use(SpokenAbbreviations.DEFAULTS));
        return SpokenAbbreviations.DEFAULTS;
    }

    static List<Entry> clean(List<Entry> requested) {
        Set<String> seen = new LinkedHashSet<>();
        List<Entry> kept = new ArrayList<>();
        for (Entry e : requested) {
            if (e == null) {
                throw new IllegalArgumentException("An abbreviation cannot be empty");
            }
            String written = e.written() == null ? "" : e.written().trim();
            String spoken = e.spoken() == null ? "" : e.spoken().trim();
            if (written.isEmpty() && spoken.isEmpty()) {
                continue;
            }
            if (written.isEmpty() || spoken.isEmpty()) {
                throw new IllegalArgumentException("Each abbreviation needs both the written and the spoken form");
            }
            if (written.length() > MAX_LENGTH || spoken.length() > MAX_LENGTH) {
                throw new IllegalArgumentException("An abbreviation is at most " + MAX_LENGTH + " characters");
            }
            if (seen.add(written.toLowerCase(Locale.ROOT))) {
                kept.add(new Entry(written, spoken));
            }
        }
        for (Entry spokenSide : kept) {
            for (Entry writtenSide : kept) {
                if (SpokenAbbreviations.occursIn(writtenSide.written(), spokenSide.spoken())) {
                    throw new IllegalArgumentException("\"" + spokenSide.spoken() + "\" contains \""
                            + writtenSide.written() + "\", which is itself an abbreviation, so it would be said twice");
                }
            }
        }
        if (kept.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("At most " + MAX_ENTRIES + " abbreviations");
        }
        return kept;
    }
}
