package dev.monkeypatch.rctiming.simulator;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Asks RCTC which heat is on the track, using its token API ({@code /api/ext/v1}) with a read-only token: the events,
 * each event's races with their status, and the entries with their transponders. Nothing is written to RCTC. The
 * API is off by default, and an admin makes the token under Admin, API tokens.
 *
 * <p>Called from {@link FollowMode}'s polling thread. Events that are not completed or drafts are searched, up to
 * six a poll (see {@link #eventsToSearch}), for a race that is running, else stopped, else on the grid. The entries
 * are fetched again only when the race changes. The race's clock (the anonymous {@code /api/v1/boards} one) says
 * how a stagger start is spaced and when the race started, so a poll of a running race makes one more request.
 * A race still live in a completed event is not seen.
 */
final class RctcHeatSource {

    /**
     * How many events' races are read in one poll: with the events list that is seven requests, 84 a minute at one
     * poll every five seconds, inside the token's 120.
     */
    private static final int EVENTS_PER_POLL = 6;
    /** How often RCTC is asked while no race is on the grid, ms. */
    static final long POLL_MS = 5_000;
    /** How often the race on the grid is asked about, ms. */
    static final long GRID_POLL_MS = 1_000;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String baseUrl;
    private final String token;
    private long cachedRace = -1;
    /** The heat last returned, so a race on the grid is asked about cheaply. Written by the polling thread. */
    private volatile HeatTracker.Heat lastHeat;
    private long cachedStagger;
    private long cachedLoop;
    private long hotEvent = -1;
    private int cursor;
    private List<List<String>> cachedEntries = List.of();
    private List<Integer> cachedSlots = List.of();

    /**
     * @param baseUrl RCTC's address, such as {@code http://localhost:8080}
     * @param token   an API token with the read scope
     */
    RctcHeatSource(String baseUrl, String token) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.token = token;
    }

    /**
     * The heat on the track now. While the last heat was on the grid this first asks only for that race's status,
     * and does the full search when it has changed, or when that question fails. Meant for one polling thread:
     * with several clients each polls, and the request rate multiplies.
     *
     * @return the heat, or {@code null} if no race is on the grid, running or stopped
     * @throws IOException if RCTC cannot be reached or refuses the token
     */
    HeatTracker.Heat current() throws IOException, InterruptedException {
        HeatTracker.Heat shown = lastHeat;
        if (onGrid(shown)) {
            // On the grid only the race's own status is asked for, once a second, so the start is seen within a second
            try {
                Map<?, ?> race = (Map<?, ?>) get("/api/ext/v1/races/" + shown.raceId());
                if ("GRID".equals(String.valueOf(race.get("status")))) {
                    return shown;
                }
            } catch (IOException e) {
                // The race may be gone (deleted, its meeting made a draft) or RCTC restarted: search again
            }
        }
        try {
            lastHeat = search();
        } catch (IOException | RuntimeException e) {
            // Back to the slow poll until RCTC answers, and not stuck on a race that is no longer there
            lastHeat = null;
            throw e;
        }
        return lastHeat;
    }

    private static boolean onGrid(HeatTracker.Heat heat) {
        return heat != null && "GRID".equals(heat.status());
    }

    /**
     * How long to wait before the next {@link #current}: a second while a race is on the grid, since the start is
     * what the simulator must not be late for (see {@link HeatTracker}), else {@value #POLL_MS} ms. Grid polls are one
     * request each, 60 a minute.
     */
    long pollDelayMs() {
        HeatTracker.Heat shown = lastHeat;
        return onGrid(shown) ? GRID_POLL_MS : POLL_MS;
    }

    private HeatTracker.Heat search() throws IOException, InterruptedException {
        List<Map<?, ?>> all = new ArrayList<>();
        for (Object e : (List<?>) get("/api/ext/v1/events")) {
            all.add((Map<?, ?>) e);
        }
        List<Long> toSearch = eventsToSearch(all, hotEvent, cursor, EVENTS_PER_POLL);
        cursor += EVENTS_PER_POLL - EVENTS_PER_POLL / 2;
        long bestEvent = -1;
        long bestRace = -1;
        String bestStatus = null;
        for (long eventId : toSearch) {
            for (Object r : (List<?>) get("/api/ext/v1/events/" + eventId + "/races")) {
                Map<?, ?> race = (Map<?, ?>) r;
                String status = String.valueOf(race.get("status"));
                if (rank(status) > rank(bestStatus)) {
                    bestEvent = eventId;
                    bestRace = ((Number) race.get("raceId")).longValue();
                    bestStatus = status;
                }
            }
        }
        hotEvent = bestStatus == null ? -1 : bestEvent;
        if (bestStatus == null) {
            return null;
        }
        boolean running = bestStatus.equals("RUNNING");
        double startedAt = 0;
        if (bestRace != cachedRace || running) {
            // The race clock says how a stagger start is spaced and, while running, how long the race has been going
            long received = System.currentTimeMillis();
            Map<?, ?> clock = (Map<?, ?>) get("/api/v1/boards/races/" + bestRace + "/clock");
            long stagger = number(clock.get("staggerIntervalMs"));
            long loop = number(clock.get("startLineToLoopMs"));
            if (bestRace != cachedRace) {
                List<Integer> slots = new ArrayList<>();
                cachedEntries = entriesOf(bestEvent, bestRace, slots);
                cachedSlots = slots;
                cachedRace = bestRace;
            }
            cachedStagger = stagger;
            cachedLoop = loop;
            if (running) {
                startedAt = startedAtMs(received, number(clock.get("elapsedMs")));
            }
        }
        return new HeatTracker.Heat(bestRace, bestStatus, cachedEntries, cachedStagger, cachedLoop, startedAt,
                cachedSlots);
    }

    /**
     * Which events to read the races of in one poll. Completed events and drafts are skipped: a race is not normally
     * live in them. The rest are tried in order: the event that had the live race last time, then those in progress,
     * then the others, newest first. If there are more than {@code max} of them, the first half of the slots are
     * always these, and the other half rotate through the rest, advancing by {@code max - max / 2} each poll, so a
     * live race in an old meeting is found within a few polls.
     *
     * @param events   the events as RCTC lists them
     * @param hotEvent the event the live race was in last time, or -1
     * @param cursor   how far along the rotation has got; any number
     * @param max      how many events to return at most
     * @return event ids, at most {@code max}
     */
    static List<Long> eventsToSearch(List<Map<?, ?>> events, long hotEvent, int cursor, int max) {
        List<Map<?, ?>> open = new ArrayList<>();
        for (Map<?, ?> e : events) {
            String status = String.valueOf(e.get("status"));
            if (!status.equals("COMPLETED") && !status.equals("DRAFT")) {
                open.add(e);
            }
        }
        open.sort(Comparator
                .comparing((Map<?, ?> e) -> ((Number) e.get("id")).longValue() == hotEvent ? 0
                        : "IN_PROGRESS".equals(String.valueOf(e.get("status"))) ? 1 : 2)
                .thenComparing(Comparator.comparingLong((Map<?, ?> e) -> ((Number) e.get("id")).longValue())
                        .reversed()));
        List<Long> ids = new ArrayList<>();
        for (Map<?, ?> e : open) {
            ids.add(((Number) e.get("id")).longValue());
        }
        if (ids.size() <= max) {
            return ids;
        }
        // The first half of the slots are fixed (hot, then in progress, then newest); the rest rotate
        int fixed = max / 2;
        List<Long> result = new ArrayList<>(ids.subList(0, fixed));
        List<Long> rest = ids.subList(fixed, ids.size());
        for (int i = 0; i < max - fixed; i++) {
            result.add(rest.get(Math.floorMod(cursor + i, rest.size())));
        }
        return result;
    }

    /** A JSON number as a long, 0 for a missing one. */
    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    /**
     * When a race started on this machine's clock: the moment the answer arrived less the race time so far, so that a
     * different clock on the RCTC machine does not matter. Zero when the race clock had not started.
     */
    static double startedAtMs(long receivedMs, long elapsedMs) {
        return elapsedMs > 0 ? receivedMs - elapsedMs : 0;
    }

    /** How live a status is: running beats stopped beats on the grid; anything else is not live. */
    private static int rank(String status) {
        if (status == null) {
            return 0;
        }
        return switch (status) {
            case "RUNNING" -> 3;
            case "STOPPED" -> 2;
            case "GRID" -> 1;
            default -> 0;
        };
    }

    private List<List<String>> entriesOf(long eventId, long raceId, List<Integer> slotsOut)
            throws IOException, InterruptedException {
        Map<?, ?> all = (Map<?, ?>) get("/api/ext/v1/events/" + eventId + "/entries");
        List<List<String>> entries = new ArrayList<>();
        for (Object r : (List<?>) all.get("races")) {
            Map<?, ?> race = (Map<?, ?>) r;
            if (((Number) race.get("raceId")).longValue() != raceId) {
                continue;
            }
            for (Object e : (List<?>) race.get("entries")) {
                List<String> transponders = new ArrayList<>();
                Object list = ((Map<?, ?>) e).get("transponders");
                if (list instanceof List<?> l) {
                    for (Object t : l) {
                        // Only plain digits and letters go into an RC-4 line
                        if (t instanceof String text && text.matches("[0-9A-Za-z]+")) {
                            transponders.add(text);
                        }
                    }
                }
                entries.add(transponders);
                Object slot = ((Map<?, ?>) e).get("gridSlot");
                slotsOut.add(slot instanceof Number n ? n.intValue() : entries.size() - 1);
            }
        }
        return entries;
    }

    private Object get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(5))
                .GET().build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("RCTC answered " + response.statusCode() + " for " + path
                    + (response.statusCode() == 401 || response.statusCode() == 403
                    ? " (check the token has the read scope and the integration API is on)" : ""));
        }
        return MiniJson.parse(response.body());
    }
}
