package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.apitoken.ApiToken;
import dev.monkeypatch.rctiming.apitoken.ApiTokenScope;

import java.time.Instant;
import java.util.List;

/**
 * An API token as the admin list shows it (#750): never its value, only the first characters ({@code prefix}) to
 * tell it apart. {@code revokedAt} is set once it is revoked; {@code lastUsedAt} is accurate to the minute.
 */
public record ApiTokenDto(long id, String name, String prefix, List<ApiTokenScope> scopes, Instant createdAt,
                          Instant expiresAt, Instant lastUsedAt, Instant revokedAt) {

    public static ApiTokenDto from(ApiToken t) {
        return new ApiTokenDto(t.getId(), t.getName(), t.getTokenPrefix(), List.copyOf(t.scopeSet()),
                t.getCreatedAt(), t.getExpiresAt(), t.getLastUsedAt(), t.getRevokedAt());
    }
}
