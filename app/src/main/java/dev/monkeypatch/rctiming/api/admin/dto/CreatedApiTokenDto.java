package dev.monkeypatch.rctiming.api.admin.dto;

import dev.monkeypatch.rctiming.apitoken.ApiTokenService;

/**
 * A token just made (#750). {@code value} is the token itself, shown here and nowhere else: only its hash is stored,
 * so an admin who loses it makes a new one.
 */
public record CreatedApiTokenDto(ApiTokenDto token, String value) {

    public static CreatedApiTokenDto from(ApiTokenService.Created created) {
        return new CreatedApiTokenDto(ApiTokenDto.from(created.token()), created.rawValue());
    }
}
