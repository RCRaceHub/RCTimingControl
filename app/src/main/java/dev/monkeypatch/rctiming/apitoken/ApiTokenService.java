package dev.monkeypatch.rctiming.apitoken;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Makes, lists, revokes and checks the API tokens outside tools use on {@code /api/ext/v1} (#750). A token is
 * {@value #PREFIX} followed by 32 random bytes, shown to the admin once when it is made; only its SHA-256 hash is
 * stored (it is a random secret, so a fast hash is right, as for refresh tokens). Every change is audited, never
 * with the token. The admin endpoints are {@code api/admin/AdminApiTokenController}; the check on each request is
 * {@code security/ExtTokenFilter}, on the request thread.
 */
@Service
public class ApiTokenService {

    /** What every token starts with, so a leaked one is easy to recognise and to scan for. */
    public static final String PREFIX = "rct_";

    private static final Logger log = LoggerFactory.getLogger(ApiTokenService.class);
    private static final int SHOWN_PREFIX_LENGTH = 8;
    /** A use is written at most this often per token, so a busy tool does not make a write per request. */
    private static final Duration LAST_USED_GRANULARITY = Duration.ofMinutes(1);

    private final ApiTokenRepository tokens;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public ApiTokenService(ApiTokenRepository tokens, AuditService audit) {
        this(tokens, audit, Clock.systemUTC());
    }

    ApiTokenService(ApiTokenRepository tokens, AuditService audit, Clock clock) {
        this.tokens = tokens;
        this.audit = audit;
        this.clock = clock;
    }

    /** A token just made: the stored row and the raw value, which exists only here and is never stored. */
    public record Created(ApiToken token, String rawValue) {}

    /**
     * Makes a token. Audited ({@code API_TOKEN_CREATED}, with its name, scopes and expiry, not its value).
     *
     * @param expiresAt when it stops working, or null for never
     * @throws IllegalArgumentException (400) for a blank or over-long name, no scope, or an expiry in the past
     */
    @Transactional
    public Created create(Actor actor, String name, Set<ApiTokenScope> scopes, Instant expiresAt) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > 100) {
            throw new IllegalArgumentException("A token needs a name of 1 to 100 characters");
        }
        if (scopes == null || scopes.isEmpty() || scopes.contains(null)) {
            throw new IllegalArgumentException("A token needs at least one scope");
        }
        Instant now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("The expiry must be in the future");
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        ApiToken token = new ApiToken();
        token.setName(trimmed);
        token.setTokenHash(hash(raw));
        token.setTokenPrefix(raw.substring(0, PREFIX.length() + SHOWN_PREFIX_LENGTH));
        token.setScopeSet(scopes);
        token.setCreatedByUserId(actor.userId());
        token.setExpiresAt(expiresAt);
        ApiToken saved = tokens.save(token);
        audit.entry(actor, "API_TOKEN_CREATED").entity("api_token", saved.getId())
                .summary("Made the API token " + saved.getName())
                .after(summary(saved)).record();
        return new Created(saved, raw);
    }

    /** Every token, newest first, revoked ones included; never the values. */
    public List<ApiToken> list() {
        return tokens.findAllNewestFirst();
    }

    /**
     * Revokes a token for good; one already revoked stays as it was. Audited ({@code API_TOKEN_REVOKED}).
     *
     * @throws EntityNotFoundException (404) if there is no such token
     */
    @Transactional
    public void revoke(Actor actor, long id) {
        ApiToken token = tokens.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("API token not found: " + id));
        if (token.getRevokedAt() != null) {
            return;
        }
        token.setRevokedAt(clock.instant());
        tokens.save(token);
        audit.entry(actor, "API_TOKEN_REVOKED").entity("api_token", id)
                .summary("Revoked the API token " + token.getName()).record();
    }

    /**
     * The token a presented value belongs to, if it is one that can be used now. Records the use (to the minute).
     * Runs on the request thread for every {@code /api/ext/v1} call; nothing here says why a value was refused.
     *
     * <p>Not transactional on purpose: the lookup reads on the read pool, so a flood of wrong tokens never queues for
     * the single write connection the timing thread needs. Only a use more than a minute stale is written, in its own
     * short transaction, and a failure there (a busy database) is ignored: the token is valid either way.
     */
    public Optional<ApiToken> authenticate(String rawValue) {
        if (rawValue == null || !rawValue.startsWith(PREFIX)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Optional<ApiToken> found = tokens.findByTokenHash(hash(rawValue)).filter(t -> t.activeAt(now));
        found.filter(t -> t.getLastUsedAt() == null
                        || t.getLastUsedAt().isBefore(now.minus(LAST_USED_GRANULARITY)))
                .ifPresent(t -> recordUse(t, now));
        return found;
    }

    private void recordUse(ApiToken token, Instant now) {
        try {
            tokens.touchLastUsed(token.getId(), now);
        } catch (RuntimeException e) {
            log.debug("Could not record the use of API token {}", token.getId(), e);
        }
    }

    private static Map<String, Object> summary(ApiToken t) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", t.getName());
        values.put("scopes", t.getScopes());
        values.put("expiresAt", t.getExpiresAt() == null ? null : t.getExpiresAt().toString());
        return values;
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
