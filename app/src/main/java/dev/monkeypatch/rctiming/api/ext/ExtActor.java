package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.apitoken.ApiTokenPrincipal;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import org.springframework.security.core.Authentication;

/** Who an action by an API token is recorded as in the audit log: {@code system:api-token:<name> (<prefix>)}. */
final class ExtActor {

    private ExtActor() {
    }

    static Actor of(Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof ApiTokenPrincipal token)) {
            throw new IllegalStateException("An outside-tool action without an API token");
        }
        return Actor.system("api-token:" + token.name() + " (" + token.prefix() + ")");
    }
}
