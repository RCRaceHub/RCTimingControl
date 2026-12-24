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
 * <p>Called from {@link FollowMode}'s polling thread. The newest few events are searched for a race that is on the
 * grid, running or stopped, and the first found wins.
 */
final class RctcHeatSource {

    /** How many of the newest events to look through. */
    private static final int EVENTS_TO_SEARCH = 5;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final String baseUrl;
    private final String token;

    /**
     * @param baseUrl RCTC's address, such as {@code http://localhost:8080}
     * @param token   an API token with the read scope
     */
    RctcHeatSource(String baseUrl, String token) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.token = token;
    }

    /**
     * The heat on the track now.
     *
     * @return the heat, or {@code null} if no race is on the grid, running or stopped
     * @throws IOException if RCTC cannot be reached or refuses the token
     */
    HeatTracker.Heat current() throws IOException, InterruptedException {
        List<?> events = (List<?>) get("/api/ext/v1/events");
        List<Map<?, ?>> newest = new ArrayList<>();
        for (Object e : events) {
            newest.add((Map<?, ?>) e);
        }
        newest.sort(Comparator.comparingDouble((Map<?, ?> e) -> ((Number) e.get("id")).doubleValue()).reversed());
        for (Map<?, ?> event : newest.subList(0, Math.min(EVENTS_TO_SEARCH, newest.size()))) {
            long eventId = ((Number) event.get("id")).longValue();
            for (Object r : (List<?>) get("/api/ext/v1/events/" + eventId + "/races")) {
                Map<?, ?> race = (Map<?, ?>) r;
                String status = String.valueOf(race.get("status"));
                if (status.equals("GRID") || status.equals("RUNNING") || status.equals("STOPPED")) {
                    long raceId = ((Number) race.get("raceId")).longValue();
                    return new HeatTracker.Heat(raceId, status, entriesOf(eventId, raceId));
                }
            }
        }
        return null;
    }

    private List<List<String>> entriesOf(long eventId, long raceId) throws IOException, InterruptedException {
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
                        transponders.add(String.valueOf(t));
                    }
                }
                entries.add(transponders);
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
