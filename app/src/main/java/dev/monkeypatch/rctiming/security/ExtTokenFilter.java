package dev.monkeypatch.rctiming.security;

import dev.monkeypatch.rctiming.apitoken.ApiTokenPrincipal;
import dev.monkeypatch.rctiming.apitoken.ApiTokenScope;
import dev.monkeypatch.rctiming.apitoken.ApiTokenService;
import dev.monkeypatch.rctiming.config.PublicApiProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Signs a request to {@code /api/ext/v1} in from its {@code Authorization: Bearer rct_...} API token (#750), on the
 * request thread, ahead of the security rules (see {@link SecurityConfig}). It touches nothing else: a token is
 * ignored on every other path, and an official's token is ignored here.
 *
 * <p>The integration switch ({@code rctiming.public-api.enabled}) is checked first: while it is off every address
 * under the path is answered 404 as if it did not exist, and the token is never looked up. With the switch on, a
 * valid token becomes an authentication holding {@link #AUTHORITY} and one {@code SCOPE_<name>} authority per scope;
 * a missing, unknown, revoked or expired token leaves the request anonymous, and the rules answer 401.
 */
@Component
@EnableConfigurationProperties(PublicApiProperties.class)
public class ExtTokenFilter extends OncePerRequestFilter {

    /** Held by every request signed in with an API token; the rule for the path asks for it. */
    public static final String AUTHORITY = "API_TOKEN";

    private static final String PATH = "/api/ext/v1";

    private final ApiTokenService tokens;
    private final PublicApiProperties properties;

    public ExtTokenFilter(ApiTokenService tokens, PublicApiProperties properties) {
        this.tokens = tokens;
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return !(path.equals(PATH) || path.startsWith(PATH + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!properties.enabled()) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Not Found\",\"status\":404,"
                    + "\"detail\":\"The public data API is switched off\"}");
            return;
        }
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            tokens.authenticate(header.substring(7).strip()).map(ApiTokenPrincipal::of).ifPresent(ExtTokenFilter::signIn);
        }
        chain.doFilter(request, response);
    }

    /** The authority a token holds for a scope, which {@code SecurityConfig} asks for on each address. */
    public static String authorityOf(ApiTokenScope scope) {
        return "SCOPE_" + scope.name();
    }

    private static void signIn(ApiTokenPrincipal principal) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(AUTHORITY));
        principal.scopes().forEach(scope -> authorities.add(new SimpleGrantedAuthority(authorityOf(scope))));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, authorities));
    }
}
