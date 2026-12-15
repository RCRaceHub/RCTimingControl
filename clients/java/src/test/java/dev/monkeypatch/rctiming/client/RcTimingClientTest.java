package dev.monkeypatch.rctiming.client;

import com.sun.net.httpserver.HttpServer;
import dev.monkeypatch.rctiming.client.ext.model.ExtAnnouncementRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** The generated clients talk to a server as the specs say, and the token client sends its bearer. */
class RcTimingClientTest {

    /** What the fake server saw. */
    private record Seen(String method, String path, String authorization, String body) {}

    private HttpServer server;
    private final List<Seen> seen = new CopyOnWriteArrayList<>();
    private String baseUrl;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            seen.add(new Seen(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"), body));
            if (exchange.getRequestURI().getPath().endsWith("/whoami")) {
                exchange.getResponseHeaders().add("Retry-After", "7");
                exchange.sendResponseHeaders(429, -1);
                exchange.close();
                return;
            }
            byte[] reply = exchange.getRequestURI().getPath().endsWith("/announcements")
                    ? "{\"id\":\"c1\",\"raceId\":12}".getBytes(StandardCharsets.UTF_8)
                    : "[]".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(exchange.getRequestURI().getPath().endsWith("/announcements") ? 202 : 200,
                    reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void thePublicClientReadsEventsWithNoCredentials() throws Exception {
        var events = RcTimingClient.publicData(baseUrl).publicDataEvents();

        assertThat(events).isEmpty();
        assertThat(seen).singleElement().satisfies(s -> {
            assertThat(s.method()).isEqualTo("GET");
            assertThat(s.path()).isEqualTo("/api/v1/public/events");
            assertThat(s.authorization()).isNull();
        });
    }

    @Test
    void theTokenClientSendsItsBearerAndItsBody() throws Exception {
        var rc = RcTimingClient.withToken(baseUrl, "rct_secret");

        var reply = rc.announcements().extAnnouncementAnnounce(new ExtAnnouncementRequest().raceId(12L).text("Lunch is ready"));

        assertThat(reply.getRaceId()).isEqualTo(12L);
        assertThat(seen).singleElement().satisfies(s -> {
            assertThat(s.method()).isEqualTo("POST");
            assertThat(s.path()).isEqualTo("/api/ext/v1/announcements");
            assertThat(s.authorization()).isEqualTo("Bearer rct_secret");
            assertThat(s.body()).contains("\"raceId\":12").contains("Lunch is ready");
        });
    }

    @Test
    void aRefusalComesBackAsAnApiExceptionWithItsStatusAndRetryAfter() {
        var rc = RcTimingClient.withToken(baseUrl, "rct_x");

        var thrown = org.assertj.core.api.Assertions.catchThrowableOfType(
                dev.monkeypatch.rctiming.client.ext.invoker.ApiException.class, () -> rc.whoAmI().extWhoAmIWhoAmI());

        assertThat(thrown).isNotNull();
        assertThat(thrown.getCode()).isEqualTo(429);
        assertThat(thrown.getResponseHeaders().firstValue("Retry-After")).contains("7");
    }

    @Test
    void theTokenClientReadsThroughTheReadPart() throws Exception {
        RcTimingClient.withToken(baseUrl, "rct_x").read().extReadEvents();

        assertThat(seen).singleElement().satisfies(s -> assertThat(s.path()).isEqualTo("/api/ext/v1/events"));
    }
}
