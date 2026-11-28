package dev.monkeypatch.rctiming.resultsexport;

import dev.monkeypatch.rctiming.modules.ModuleSwitch;
import dev.monkeypatch.rctiming.domain.racehub.RaceHubResultsEndpoint;
import dev.monkeypatch.rctiming.domain.event.Event;
import dev.monkeypatch.rctiming.domain.event.EventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sends queued results exports to RaceHub (#27). Runs on a scheduler thread, so race control never waits on
 * the network. A failed send is tried again with a growing delay, up to {@link #MAX_BACKOFF}; exports of one
 * event go in revision order, and a newer one replaces any that have not gone yet.
 *
 * <p>A failed export holds back only its own event: the rest of the pass carries on, so one event RaceHub
 * refuses does not stop the others reaching it. Whatever the answer, the export is tried again later; a
 * refusal is never given up on, and its reason stays on the export for the admin to read.
 *
 * <p>The scheduler has several threads ({@code spring.task.scheduling.pool.size}), so a slow RaceHub (5 s to
 * connect, 20 s to read) does not delay the decoder check, the announcements or the backup. This job and the
 * queuing in {@code ResultsExportTriggers} may therefore run together; the outbox's updates are guarded to
 * allow for it.
 *
 * <p>RaceHub answers {@code 200 {"status":"ignored","revision":N}} when it already holds revision N or higher. That
 * happens after a reinstall or reset, when RCTC counts from 1 again. An automatic export is then left failed, with
 * the revision RaceHub holds in its error, so nothing is silently lost and RaceHub is never overwritten unasked.
 * An export queued by an official's Re-upload is forced: the sender lifts the event's counter above N and queues the
 * whole event again, so the results reach RaceHub as the next revision up (see
 * {@link ResultsExportService#rebaseAboveHeld}). An export RaceHub holds at exactly its own revision is a repeat
 * whose answer was lost, and counts as sent.
 *
 * <p>Each request carries an {@code Idempotency-Key} made from the event and revision, and the body carries the
 * revision, so sending the same export twice is safe.
 */
@Component
public class ResultsSender {

    static final Duration FIRST_BACKOFF = Duration.ofSeconds(30);
    static final Duration MAX_BACKOFF = Duration.ofMinutes(30);
    private static final int MAX_ERROR_LENGTH = 500;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Logger log = LoggerFactory.getLogger(ResultsSender.class);

    private final ResultsOutboxRepository outboxRepository;
    private final EventRepository eventRepository;
    private final RaceHubResultsEndpoint endpoint;
    private final ResultsExportService exportService;
    private final RestClient restClient;
    private final Clock clock;
    private final ModuleSwitch moduleSwitch;

    @Autowired
    public ResultsSender(ResultsOutboxRepository outboxRepository, EventRepository eventRepository,
                         RaceHubResultsEndpoint endpoint, ResultsExportService exportService,
                         ModuleSwitch moduleSwitch, RestClient.Builder restClientBuilder) {
        this(outboxRepository, eventRepository, endpoint, exportService, moduleSwitch, restClientBuilder,
                Clock.systemUTC());
    }

    ResultsSender(ResultsOutboxRepository outboxRepository, EventRepository eventRepository,
                  RaceHubResultsEndpoint endpoint, ResultsExportService exportService, ModuleSwitch moduleSwitch,
                  RestClient.Builder restClientBuilder, Clock clock) {
        this.moduleSwitch = moduleSwitch;
        this.outboxRepository = outboxRepository;
        this.eventRepository = eventRepository;
        this.endpoint = endpoint;
        this.exportService = exportService;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        this.restClient = restClientBuilder.requestFactory(requestFactory).build();
        this.clock = clock;
    }

    /**
     * One pass over the exports that are due, oldest first. Does nothing until the address and key are set, so
     * exports wait in the outbox. Never throws: a failure to record an outcome is logged and the export is sent
     * again on the next pass.
     */
    @Scheduled(initialDelay = 15_000, fixedDelayString = "${rctiming.racehub.send-interval-ms:15000}")
    public void sendDue() {
        if (!moduleSwitch.isEnabled(ResultsExportModule.ID) || !endpoint.snapshot().sendingEnabled()) {
            return;
        }
        List<ResultsOutboxItem> due = outboxRepository.findByStatusInAndNextAttemptAtLessThanEqualOrderByIdAsc(
                EnumSet.of(OutboxStatus.QUEUED, OutboxStatus.FAILED), clock.instant());
        // Events whose export failed in this pass: their later exports wait, so an event's exports never go
        // out of order, but other events carry on
        Set<Long> heldBack = new HashSet<>();
        for (ResultsOutboxItem item : due) {
            if (heldBack.contains(item.getEventId())) {
                continue;
            }
            try {
                if (!send(item)) {
                    heldBack.add(item.getEventId());
                }
            } catch (RuntimeException e) {
                // Recording the outcome failed (the database); the next pass sends it again, which is safe
                log.error("Could not record the send of results export revision {} of event {}",
                        item.getRevision(), item.getEventId(), e);
                heldBack.add(item.getEventId());
            }
        }
    }

    /**
     * Sends one export and records the outcome. Returns whether it was accepted. A {@code 2xx} counts, unless
     * RaceHub says it ignored the export: a forced one is superseded by the event queued again above RaceHub's
     * revision (returns false, so the pass leaves the event's other exports for the next one), any other fails with
     * the revision RaceHub holds. Every other answer, and a connection failure, is recorded as a failed attempt
     * with a retry time. Blocks the
     * scheduler thread for up to the connect and read timeouts.
     */
    boolean send(ResultsOutboxItem item) {
        String key = idempotencyKey(item);
        URI url = endpoint.resultsUrl();
        if (url == null) {
            // The address was cleared since this pass began; the export waits like any other failure
            return failed(item, "No RaceHub address is set");
        }
        String answer;
        try {
            answer = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> {
                        h.setBearerAuth(endpoint.token());
                        h.set("Idempotency-Key", key);
                        endpoint.accessHeaders(url).forEach(h::set);
                    })
                    .body(item.getPayload())
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            return failed(item, "RaceHub answered " + e.getStatusCode().value() + ": " + e.getResponseBodyAsString());
        } catch (RuntimeException e) {
            return failed(item, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
        long held = ignoredAtRevision(answer);
        if (held >= 0) {
            if (held == item.getRevision() && item.getAttempts() > 0) {
                // RaceHub has exactly this revision and an earlier try of it may have saved without the answer
                // arriving: a repeat. A first try is not, since a reinstalled RCTC can reach the same number
                outboxRepository.recordSent(item.getId(), clock.instant());
                return true;
            }
            if (!item.isForced()) {
                return failed(item, "RaceHub already holds revision " + held + " for this meeting, so it ignored "
                        + "revision " + item.getRevision() + ". Press Re-upload to replace what it holds.");
            }
            return rebase(item, held);
        }
        outboxRepository.recordSent(item.getId(), clock.instant());
        log.info("Sent results export revision {} of event {} to RaceHub", item.getRevision(), item.getEventId());
        return true;
    }

    /**
     * The revision RaceHub says it already holds when it ignored the export, or -1 when it accepted it (or its
     * answer is not the JSON it normally sends, which counts as accepted as before).
     */
    private static long ignoredAtRevision(String answer) {
        if (answer == null || answer.isBlank()) {
            return -1;
        }
        try {
            JsonNode json = JSON.readTree(answer);
            if ("ignored".equals(json.path("status").asString(""))
                    && json.path("revision").isIntegralNumber()) {
                return json.path("revision").asLong();
            }
        } catch (RuntimeException e) {
            log.debug("RaceHub's answer to a results export was not JSON: {}", e.getMessage());
        }
        return -1;
    }

    /**
     * RaceHub already holds revision {@code held} or higher, so this forced export changed nothing there. Queue
     * the event again one above it. Returns false, like a failure, so the pass skips the event's other exports; the
     * ignored one is superseded, not failed, and the new export goes on the next pass.
     */
    private boolean rebase(ResultsOutboxItem item, long held) {
        log.warn("RaceHub ignored results export revision {} of event {}: it already holds revision {}. "
                + "Queuing the results again above it.", item.getRevision(), item.getEventId(), held);
        try {
            exportService.rebaseAboveHeld(item.getEventId(), held, item.getReason());
            return false;
        } catch (RuntimeException e) {
            return failed(item, "RaceHub holds revision " + held + " and the results could not be queued above it: "
                    + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    private boolean failed(ResultsOutboxItem item, String error) {
        int attempts = item.getAttempts() + 1;
        String lastError = error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
        outboxRepository.recordFailure(item.getId(), lastError, clock.instant().plus(backoff(attempts)));
        log.warn("Results export revision {} of event {} not sent (attempt {}): {}",
                item.getRevision(), item.getEventId(), attempts, lastError);
        return false;
    }

    /** 30 s after the first failure, doubling each time, never more than 30 minutes. */
    static Duration backoff(int attempts) {
        int doublings = Math.min(Math.max(attempts - 1, 0), 16);
        Duration delay = FIRST_BACKOFF.multipliedBy(1L << doublings);
        return delay.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : delay;
    }

    /** Stable for one revision of one RaceHub event, whichever laptop sends it and however often. */
    private String idempotencyKey(ResultsOutboxItem item) {
        String racehubEventId = eventRepository.findById(item.getEventId())
                .map(Event::getRacehubEventId)
                .orElse("rctc-event-" + item.getEventId());
        return "rctc-results-" + racehubEventId + "-r" + item.getRevision();
    }
}
