package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.apitoken.ApiTokenScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Set;

/** The body of {@code POST /api/v1/admin/api-tokens} (#750). {@code expiresAt} is optional; none means it never expires. */
public record CreateApiTokenRequest(@NotBlank @Size(max = 100) String name, @NotEmpty Set<@NotNull ApiTokenScope> scopes,
                                    Instant expiresAt) {
}
