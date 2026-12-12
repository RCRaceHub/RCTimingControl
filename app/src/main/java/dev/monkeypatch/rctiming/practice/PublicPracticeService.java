package dev.monkeypatch.rctiming.practice;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.practice.PracticeStatus;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.practice.dto.PracticeSessionDto;
import dev.monkeypatch.rctiming.practice.dto.PublicPracticeDto;
import dev.monkeypatch.rctiming.practice.dto.PublicPracticeRowDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * What drivers see of open practice on their own phones (the {@code publicPractice} experiment): the running session's
 * table, or the latest one that ended in the last {@link #ENDED_SHOWN_FOR} shown as ended, without transponder
 * numbers, user ids or cars no one has named. Runs on request threads and only reads, from the live in-memory state
 * while a session runs. Every phone polls every few seconds and the endpoint is anonymous, so the answer is kept for
 * {@link #KEEP_FOR} and shared by all of them rather than rebuilt (an ended session is rebuilt from its saved laps).
 */
@Service
public class PublicPracticeService {

    /** How many recent sessions are looked through for a running one. */
    private static final int RECENT_SESSIONS = 20;
    /** How long after it stopped a session is still shown, as ended. */
    static final Duration ENDED_SHOWN_FOR = Duration.ofHours(12);
    /** How long one answer is shared between phones. */
    static final Duration KEEP_FOR = Duration.ofSeconds(2);

    private final ExperimentalSettingsService experiments;
    private final PracticeSessionService sessionService;
    private final PracticeTimingService timingService;
    private final Clock clock;

    private PublicPracticeDto kept;
    private Instant keptAt = Instant.MIN;

    @Autowired
    public PublicPracticeService(ExperimentalSettingsService experiments, PracticeSessionService sessionService,
                                 PracticeTimingService timingService) {
        this(experiments, sessionService, timingService, Clock.systemUTC());
    }

    PublicPracticeService(ExperimentalSettingsService experiments, PracticeSessionService sessionService,
                          PracticeTimingService timingService, Clock clock) {
        this.experiments = experiments;
        this.sessionService = sessionService;
        this.timingService = timingService;
        this.clock = clock;
    }

    /**
     * The table to show: the running session if there is one, else the newest that stopped within the last
     * {@link #ENDED_SHOWN_FOR}, else an empty answer. A switch change reaches phones within {@link #KEEP_FOR}.
     *
     * @throws EntityNotFoundException (404) while the {@code publicPractice} switch is off, so the page is not there
     */
    public synchronized PublicPracticeDto current() {
        Instant now = clock.instant();
        if (kept != null && Duration.between(keptAt, now).compareTo(KEEP_FOR) < 0) {
            return kept;
        }
        PublicPracticeDto fresh = build(now);
        kept = fresh;
        keptAt = now;
        return fresh;
    }

    private PublicPracticeDto build(Instant now) {
        if (!experiments.isOn("publicPractice")) {
            kept = null;
            throw new EntityNotFoundException("Public practice times are not switched on");
        }
        List<PracticeSessionDto> recent = sessionService.findRecent(RECENT_SESSIONS);
        PracticeSessionDto chosen = recent.stream().filter(s -> s.status() == PracticeStatus.RUNNING).findFirst()
                .orElseGet(() -> recent.stream()
                        .filter(s -> s.status() == PracticeStatus.STOPPED && s.stoppedAt() != null
                                && Duration.between(s.stoppedAt(), now).compareTo(ENDED_SHOWN_FOR) < 0)
                        .max(Comparator.comparing(PracticeSessionDto::stoppedAt)).orElse(null));
        if (chosen == null) {
            return new PublicPracticeDto("NONE", null, null, List.of());
        }
        List<PublicPracticeRowDto> rows = timingService.getSnapshot(chosen.id()).stream()
                .filter(r -> !r.isUnknown() && r.racerName() != null && !r.racerName().isBlank())
                .map(r -> new PublicPracticeRowDto(r.position(), r.racerName().trim(), r.laps(), r.bestLapMs(),
                        r.bestConsecutiveNMs(), r.lastLapMs(), r.runs()))
                .toList();
        return new PublicPracticeDto(chosen.status().name(), chosen.name(), chosen.bestLapN(), rows);
    }
}
