package dev.monkeypatch.rctiming.security;

import dev.monkeypatch.rctiming.apitoken.ApiTokenPrincipal;
import dev.monkeypatch.rctiming.apitoken.ApiTokenRateLimiter;
import dev.monkeypatch.rctiming.apitoken.ApiTokenScope;
import dev.monkeypatch.rctiming.apitoken.ApiTokenService;
import dev.monkeypatch.rctiming.config.PublicApiProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Signs a request to {@code /api/ext/v1} in from its {@code Authorization: Bearer rct_...} API token (#750), on the
 * request thread, ahead of the security rules (see {@link SecurityConfig}). It touches nothing else: a token is
 * ignored on every other path, and an official's token is ignored here.
 *
 * <p>The integration switch ({@code rctiming.public-api.enabled}) is checked first: while it is off every address
 * under the path is answered 404 as if it did not exist, and the token is never looked up. With the switch on, a
 * valid token becomes an authentication holding {@link #AUTHORITY} and one {@code SCOPE_<name>} authority per scope;
 * a missing, unknown, revoked or expired token leaves the request anonymous, and the rules answer 401. A valid token
 * is limited to {@code rctiming.public-api.token-requests-per-minute} requests a minute, and to
 * {@code token-actions-per-minute} of those that change something (429 with {@code Retry-After} beyond that, and
 * {@code X-RateLimit-Limit} and {@code X-RateLimit-Remaining} on every answer, and {@code X-RateLimit-Actions-Remaining}
 * on one that changes something), counted before the rules so a refused
 * scope still counts.
 */
@Component
@EnableConfigurationProperties(PublicApiProperties.class)
public class ExtTokenFilter extends OncePerRequestFilter {

    /** Held by every request signed in with an API token; the rule for the path asks for it. */
    public static final String AUTHORITY = "API_TOKEN";

    private static final String PATH = "/api/ext/v1";

    private final ApiTokenService tokens;
    private final PublicApiProperties properties;
    private final ApiTokenRateLimiter limiter;
    private final ApiTokenRateLimiter actionLimiter;

    @Autowired
    public ExtTokenFilter(ApiTokenService tokens, PublicApiProperties properties) {
        this(tokens, properties, Clock.systemUTC());
    }

    ExtTokenFilter(ApiTokenService tokens, PublicApiProperties properties, Clock clock) {
        this.tokens = tokens;
        this.properties = properties;
        this.limiter = new ApiTokenRateLimiter(properties.tokenRequestsPerMinute(), clock);
        this.actionLimiter = new ApiTokenRateLimiter(properties.tokenActionsPerMinute(), clock);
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
            Optional<ApiTokenPrincipal> principal =
                    tokens.authenticate(header.substring(7).strip()).map(ApiTokenPrincipal::of);
            if (principal.isPresent()) {
                ApiTokenRateLimiter.Decision decision = limiter.acquire(principal.get().id());
                if (decision.allowed() && changesState(request)) {
                    // Actions are limited harder than reads: a loop of announcements is worse than a loop of reads
                    ApiTokenRateLimiter.Decision action = actionLimiter.acquire(principal.get().id());
                    response.setHeader("X-RateLimit-Actions-Remaining", String.valueOf(action.remaining()));
                    if (!action.allowed()) {
                        decision = action;
                    }
                }
                if (decision.limit() > 0) {
                    response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
                    response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
                }
                if (!decision.allowed()) {
                    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                    response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
                    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\","
                            + "\"status\":429,\"detail\":\"This token has used its requests for this minute\"}");
                    return;
                }
                signIn(principal.get());
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean changesState(HttpServletRequest request) {
        String method = request.getMethod();
        return !(method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS"));
    }

    /** The authority a token holds for a scope, which {@code SecurityConfig} asks for on each address. */
    public static String authorityOf(ApiTokenScope scope) {
        return "SCOPE_" + scope.name();
    }

    /** A rule for an address: a valid API token that also holds {@code scope}. */
    public static AuthorizationManager<RequestAuthorizationContext> needing(ApiTokenScope scope) {
        return AuthorizationManagers.allOf(
                AuthorityAuthorizationManager.hasAuthority(AUTHORITY),
                AuthorityAuthorizationManager.hasAuthority(authorityOf(scope)));
    }

    private static void signIn(ApiTokenPrincipal principal) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(AUTHORITY));
        principal.scopes().forEach(scope -> authorities.add(new SimpleGrantedAuthority(authorityOf(scope))));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, authorities));
    }
}
