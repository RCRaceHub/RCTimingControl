package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.apitoken.ApiToken;
import dev.monkeypatch.rctiming.apitoken.ApiTokenScope;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * The first address of the outside-tool API (#750): which token a request carries, so a tool can check its token and
 * see what it may do. Every {@code /api/ext/v1} address needs a valid API token (see {@code security/ExtTokenFilter}).
 */
@RestController
@RequestMapping("/api/ext/v1")
public class ExtWhoAmIController {

    /** The token behind a request, never its value. */
    public record WhoAmI(String name, String prefix, List<ApiTokenScope> scopes, Instant expiresAt) {}

    /** The token the request carries. {@code GET /whoami}; any scope. */
    @GetMapping("/whoami")
    public WhoAmI whoAmI(Authentication authentication) {
        ApiToken token = (ApiToken) authentication.getPrincipal();
        return new WhoAmI(token.getName(), token.getTokenPrefix(), List.copyOf(token.scopeSet()),
                token.getExpiresAt());
    }
}
