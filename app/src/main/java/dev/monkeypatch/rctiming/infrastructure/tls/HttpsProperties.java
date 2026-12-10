package dev.monkeypatch.rctiming.infrastructure.tls;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.file.Path;

/**
 * {@code rctiming.https.*}: the HTTPS connector beside the plain HTTP one (#503). On by default, so a fresh install
 * serves HTTPS with a certificate the app makes for itself; plain HTTP stays, because the decoder-side tools, boards,
 * screens and OBS keep using it.
 *
 * @param enabled     whether to serve HTTPS as well as HTTP; on by default
 * @param port        the port HTTPS listens on, which must differ from {@code server.port}
 * @param certificate optional PEM file with a certificate (and its chain, leaf first) from a real authority; when
 *                    set together with {@code privateKey} it replaces the club's own certificate authority
 * @param privateKey  optional PEM file with the private key for {@code certificate}
 * @param keyPassword the key's password, if it is encrypted; empty for none
 */
@ConfigurationProperties(prefix = "rctiming.https")
public record HttpsProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("8443") int port,
        Path certificate,
        Path privateKey,
        @DefaultValue("") String keyPassword) {

    /** Keeps the key's password out of any log line that prints the settings. */
    @Override
    public String toString() {
        return "HttpsProperties[enabled=" + enabled + ", port=" + port + ", certificate=" + certificate
                + ", privateKey=" + privateKey + "]";
    }

    /** Whether the club supplied its own certificate and key, so the app makes none. */
    public boolean custom() {
        return certificate != null && privateKey != null;
    }
}
