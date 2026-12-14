package dev.monkeypatch.rctiming.apitoken;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.persistence.InsertOnlyCreatedAt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * One row of {@code api_tokens}: a token for an outside tool (#750). Only the hash of the token is stored, never
 * the token itself; {@code tokenPrefix} is its first characters, so an admin can tell tokens apart. A token works
 * until it is revoked or passes its expiry.
 */
public class ApiToken implements InsertOnlyCreatedAt, Identified {

    private static final Logger log = LoggerFactory.getLogger(ApiToken.class);

    private Long id;
    private String name;
    private String tokenHash;
    private String tokenPrefix;
    /** The scopes as stored: a comma list of {@link ApiTokenScope} names. */
    private String scopes;
    private Long createdByUserId;
    private Instant createdAt;
    private Instant expiresAt;
    private Instant lastUsedAt;
    private Instant revokedAt;

    /** The scopes the token holds. */
    public Set<ApiTokenScope> scopeSet() {
        Set<ApiTokenScope> set = EnumSet.noneOf(ApiTokenScope.class);
        for (String name : scopes.split(",")) {
            if (!name.isBlank()) {
                try {
                    set.add(ApiTokenScope.valueOf(name.strip()));
                } catch (IllegalArgumentException e) {
                    // A scope that no longer exists grants nothing, and must not break every request or the list
                    log.warn("API token {} holds the unknown scope {}; ignored", id, name.strip());
                }
            }
        }
        return set;
    }

    /** Sets the scopes, stored in declaration order so the same set always reads the same. */
    public void setScopeSet(Set<ApiTokenScope> set) {
        StringBuilder csv = new StringBuilder();
        for (ApiTokenScope scope : ApiTokenScope.values()) {
            if (set.contains(scope)) {
                csv.append(csv.isEmpty() ? "" : ",").append(scope.name());
            }
        }
        this.scopes = csv.toString();
    }

    /** Whether the token can be used at {@code now}: not revoked and not past its expiry. */
    public boolean activeAt(Instant now) {
        return revokedAt == null && (expiresAt == null || expiresAt.isAfter(now));
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }

    public String getTokenPrefix() { return tokenPrefix; }
    public void setTokenPrefix(String tokenPrefix) { this.tokenPrefix = tokenPrefix; }

    public String getScopes() { return scopes; }
    public void setScopes(String scopes) { this.scopes = scopes; }

    public Long getCreatedByUserId() { return createdByUserId; }
    public void setCreatedByUserId(Long createdByUserId) { this.createdByUserId = createdByUserId; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }

    public Instant getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }

    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
}
