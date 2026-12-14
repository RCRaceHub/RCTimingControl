package dev.monkeypatch.rctiming.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code rctiming.public-api.*}: the switch for the public data API under {@code /api/v1/public}, the integration
 * point for other systems (#1051). Off by default, so a club opts in before anything outside its own screens can
 * read through it; the spectator boards and the older public endpoints are not affected either way. It is read
 * once at start-up, so a change needs a restart. In a container set {@code RCTIMING_PUBLICAPI_ENABLED}.
 *
 * @param enabled                whether {@code /api/v1/public/**} answers; when off every GET address under it is 404
 * @param tokenRequestsPerMinute how many requests one API token may make to {@code /api/ext/v1} in a minute, the
 *                               rest being answered 429; 0 means no limit
 * @param tokenActionsPerMinute   how many of those may change something (a screen message, an announcement), a
 *                               stricter limit on top; 0 means no extra limit
 */
@ConfigurationProperties(prefix = "rctiming.public-api")
public record PublicApiProperties(@DefaultValue("false") boolean enabled,
                                  @DefaultValue("120") int tokenRequestsPerMinute,
                                  @DefaultValue("10") int tokenActionsPerMinute) {
}
