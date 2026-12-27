package dev.monkeypatch.rctiming.domain.racecontrol;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.race.RaceAuditLabels;
import dev.monkeypatch.rctiming.practice.PracticeLapIgnoredEvent;
import dev.monkeypatch.rctiming.timing.LapIgnoredEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Writes {@code LAP_IGNORED} and {@code PRACTICE_LAP_IGNORED} audit rows for crossings left out as sooner than the
 * minimum lap (#1193), so an official can check afterwards that no real lap was lost.
 *
 * <p>Both run on the {@code @Async} pool, not the timing thread, for the reason given on {@link JumpStartAudit}. Each
 * row is a transaction of its own, and a database fault is logged and swallowed.
 */
@Component
public class MinimumLapAudit {

    private static final Logger log = LoggerFactory.getLogger(MinimumLapAudit.class);

    private final AuditService audit;
    private final RaceAuditLabels labels;

    public MinimumLapAudit(AuditService audit, RaceAuditLabels labels) {
        this.audit = audit;
        this.labels = labels;
    }

    /** Records an ignored race crossing against the race, so it shows in the race's history. */
    @Async
    @EventListener
    public void onLapIgnored(LapIgnoredEvent event) {
        try {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("entryId", event.entryId());
            after.put("sinceMs", event.sinceMs());
            after.put("minimumMs", event.minimumMs());
            audit.entry(Actor.system("timing"), "LAP_IGNORED").entity("race_entry", event.entryId())
                    .race(event.raceId()).event(labels.eventOf(event.raceId()))
                    .summary("Ignored a crossing by " + labels.driver(event.entryId()) + " in "
                            + labels.race(event.raceId()) + tooSoon(event.sinceMs(), event.minimumMs()))
                    .after(after).recordStandalone();
        } catch (RuntimeException e) {
            log.warn("Could not audit the ignored lap by entry {} in race {}", event.entryId(), event.raceId(), e);
        }
    }

    /** Records an ignored open practice crossing against its session. */
    @Async
    @EventListener
    public void onPracticeLapIgnored(PracticeLapIgnoredEvent event) {
        try {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("transponderNumber", event.transponderNumber());
            after.put("sinceMs", event.sinceMs());
            after.put("minimumMs", event.minimumMs());
            String car = event.driverName() != null ? event.driverName() : "transponder " + event.transponderNumber();
            audit.entry(Actor.system("timing"), "PRACTICE_LAP_IGNORED")
                    .entity("practice_session", event.sessionId()).event(event.eventId())
                    .summary("Ignored a practice crossing by " + car + tooSoon(event.sinceMs(), event.minimumMs()))
                    .after(after).recordStandalone();
        } catch (RuntimeException e) {
            log.warn("Could not audit an ignored lap in practice session {}", event.sessionId(), e);
        }
    }

    private static String tooSoon(long sinceMs, long minimumMs) {
        return String.format(Locale.ROOT, " (%.1f s after the last one, minimum %.1f s)", sinceMs / 1000.0,
                minimumMs / 1000.0);
    }
}
