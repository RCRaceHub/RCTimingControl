package dev.monkeypatch.rctiming.client;

import dev.monkeypatch.rctiming.client.ext.api.ExtAnnouncementControllerApi;
import dev.monkeypatch.rctiming.client.ext.api.ExtReadControllerApi;
import dev.monkeypatch.rctiming.client.ext.api.ExtScreenControllerApi;
import dev.monkeypatch.rctiming.client.ext.api.ExtWhoAmIControllerApi;
import dev.monkeypatch.rctiming.client.pub.api.PublicDataControllerApi;

import java.net.http.HttpClient;
import java.util.Objects;

/**
 * Entry point of the RCTimingControl client: the public data API with no credentials, and the token API with one.
 * The API classes behind it are generated from the OpenAPI documents at build time ({@code build.gradle.kts}); this
 * class only points them at a server and adds the token.
 *
 * <pre>{@code
 * var events = RcTimingClient.publicData("http://192.168.1.20:8080").publicDataEvents();
 * var rc = RcTimingClient.withToken("http://192.168.1.20:8080", "rct_...");
 * rc.announcements().extAnnouncementAnnounce(new ExtAnnouncementRequest().raceId(12L).text("Lunch is ready"));
 * }</pre>
 *
 * <p>Both parts need the club to have switched the integration on ({@code rctiming.public-api.enabled}); while it is
 * off every call answers 404. Token calls are limited per token and answer 429 with {@code Retry-After} beyond that.
 * Errors arrive as the generated {@code ApiException}, carrying the HTTP status.
 */
public final class RcTimingClient {

    private RcTimingClient() {
    }

    /** The public data API ({@code /api/v1/public/**}), which needs no sign-in. {@code baseUrl} is the server's address. */
    public static PublicDataControllerApi publicData(String baseUrl) {
        var client = new dev.monkeypatch.rctiming.client.pub.invoker.ApiClient();
        client.updateBaseUri(trimmed(baseUrl));
        return new PublicDataControllerApi(client);
    }

    /** The token API ({@code /api/ext/v1/**}), each part needing its own scope on the token. */
    public static Token withToken(String baseUrl, String token) {
        Objects.requireNonNull(token, "token");
        var client = new dev.monkeypatch.rctiming.client.ext.invoker.ApiClient(
                HttpClient.newBuilder(), dev.monkeypatch.rctiming.client.ext.invoker.ApiClient.createDefaultObjectMapper(),
                trimmed(baseUrl));
        client.setRequestInterceptor(request -> request.setHeader("Authorization", "Bearer " + token));
        return new Token(client);
    }

    /** The parts of the token API. */
    public record Token(dev.monkeypatch.rctiming.client.ext.invoker.ApiClient client) {

        /** Reads (scope {@code READ}): the data of the public API. */
        public ExtReadControllerApi read() {
            return new ExtReadControllerApi(client);
        }

        /** Screen messages and banners (scope {@code SCREEN_MESSAGE}). */
        public ExtScreenControllerApi screens() {
            return new ExtScreenControllerApi(client);
        }

        /** Announcements (scope {@code AUDIO_ANNOUNCE}). */
        public ExtAnnouncementControllerApi announcements() {
            return new ExtAnnouncementControllerApi(client);
        }

        /** Which token this is and what it may do (any scope). */
        public ExtWhoAmIControllerApi whoAmI() {
            return new ExtWhoAmIControllerApi(client);
        }
    }

    private static String trimmed(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
