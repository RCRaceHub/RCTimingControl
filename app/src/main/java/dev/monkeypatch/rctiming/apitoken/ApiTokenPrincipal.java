package dev.monkeypatch.rctiming.apitoken;

import java.time.Instant;
import java.util.Set;

/**
 * Who a request signed in with an API token is (#750): the token's identity and scopes, and nothing secret. It is the
 * principal of the security context, so it never holds the token's hash.
 */
public record ApiTokenPrincipal(long id, String name, String prefix, Set<ApiTokenScope> scopes, Instant expiresAt) {

    public static ApiTokenPrincipal of(ApiToken token) {
        return new ApiTokenPrincipal(token.getId(), token.getName(), token.getTokenPrefix(), token.scopeSet(),
                token.getExpiresAt());
    }
}
