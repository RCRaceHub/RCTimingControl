package dev.monkeypatch.rctiming.api.ext.dto;

import dev.monkeypatch.rctiming.apitoken.ApiTokenPrincipal;
import dev.monkeypatch.rctiming.apitoken.ApiTokenScope;

import java.time.Instant;
import java.util.List;

/** The token behind a request on {@code /api/ext/v1} (#750), never its value. */
public record WhoAmIDto(String name, String prefix, List<ApiTokenScope> scopes, Instant expiresAt) {

    public static WhoAmIDto from(ApiTokenPrincipal principal) {
        return new WhoAmIDto(principal.name(), principal.prefix(), List.copyOf(principal.scopes()),
                principal.expiresAt());
    }
}
