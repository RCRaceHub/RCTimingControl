package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.ApiTokenDto;
import dev.monkeypatch.rctiming.api.admin.dto.CreateApiTokenRequest;
import dev.monkeypatch.rctiming.api.admin.dto.CreatedApiTokenDto;
import dev.monkeypatch.rctiming.apitoken.ApiTokenService;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The API tokens for outside tools (#750), under {@code /api/v1/admin/api-tokens}. ADMIN only, for reading as well as
 * changing, since a token is a credential. They work whether or not the integration switch
 * ({@code rctiming.public-api.enabled}) is on, so a club can prepare tokens first.
 */
@RestController
@RequestMapping("/api/v1/admin/api-tokens")
@AdminOnly
public class AdminApiTokenController {

    private final ApiTokenService tokens;

    public AdminApiTokenController(ApiTokenService tokens) {
        this.tokens = tokens;
    }

    /** Every token, newest first, with its prefix but never its value. {@code GET}; ADMIN. */
    @GetMapping
    public List<ApiTokenDto> list() {
        return tokens.list().stream().map(ApiTokenDto::from).toList();
    }

    /**
     * Makes a token and returns it once. {@code POST}; ADMIN; 201; 400 for a bad name, no scope or a past expiry.
     * Audited, without the value.
     */
    @Audited("audit_log")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedApiTokenDto create(@RequestBody @Valid CreateApiTokenRequest request) {
        return CreatedApiTokenDto.from(
                tokens.create(CurrentOfficial.actor(), request.name(), request.scopes(), request.expiresAt()));
    }

    /** Revokes a token for good. {@code DELETE /{id}}; ADMIN; 204; 404 if there is no such token. Audited. */
    @Audited("audit_log")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable long id) {
        tokens.revoke(CurrentOfficial.actor(), id);
    }
}
