package dev.monkeypatch.rctiming.api.ext;

import dev.monkeypatch.rctiming.api.ext.dto.WhoAmIDto;
import dev.monkeypatch.rctiming.apitoken.ApiTokenPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The first address of the outside-tool API (#750): which token a request carries, so a tool can check its token and
 * see what it may do. Every {@code /api/ext/v1} address needs a valid API token (see {@code security/ExtTokenFilter}).
 */
@RestController
@RequestMapping("/api/ext/v1")
public class ExtWhoAmIController {

    /** The token the request carries. {@code GET /whoami}; any scope. */
    @GetMapping("/whoami")
    public WhoAmIDto whoAmI(Authentication authentication) {
        return WhoAmIDto.from((ApiTokenPrincipal) authentication.getPrincipal());
    }
}
