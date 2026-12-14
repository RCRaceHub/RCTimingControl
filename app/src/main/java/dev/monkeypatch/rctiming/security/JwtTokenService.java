package dev.monkeypatch.rctiming.security;

import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.persistence.DatabaseProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

import java.time.Clock;

/**
 * Officials' tokens. The access token is a short-lived JWT signed with HMAC-SHA256 and carries the official's
 * id, email, name and roles, so a request needs no database read to be authorised. The refresh token is not a
 * JWT but an opaque random value stored in the database ({@code AuthService}), so it can be revoked. Only its
 * SHA-256 hash is stored, so a copy of the database cannot be used to sign in.
 *
 * <p>The signing key comes from {@code app.jwt.secret} or, when that is unset, from a key file the app creates
 * in its data folder on first start ({@link JwtSecretFile}).
 */
@Service
@EnableConfigurationProperties(JwtProperties.class)
public class JwtTokenService {

    private final io.jsonwebtoken.security.MacAlgorithm signingAlg;
    private final javax.crypto.SecretKey signingKey;
    private final long accessTokenTtlMs;
    private final long refreshTokenTtlMs;

    private final Clock clock;

    @Autowired
    public JwtTokenService(JwtProperties jwt, DatabaseProperties database) {
        this(jwt, database, Clock.systemUTC());
    }

    JwtTokenService(JwtProperties jwt, DatabaseProperties database, Clock clock) {
        String base64Secret = jwt.secret();
        if (base64Secret == null || base64Secret.isBlank()) {
            base64Secret = JwtSecretFile.loadOrCreate(database.effectiveDataDirectory());
        }
        this.signingAlg = Jwts.SIG.HS256;
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret));
        this.accessTokenTtlMs = jwt.accessTokenTtlMs();
        this.refreshTokenTtlMs = jwt.refreshTokenTtlMs();
        this.clock = clock;
    }

    /**
     * A signed JWT for the official, valid for {@code app.jwt.access-token-ttl-ms} from now. The subject is the user
     * id; {@code email}, {@code firstName}, {@code lastName} and {@code roles} are claims, so changes to them reach
     * a request only with the next token.
     */
    public String generateAccessToken(User user) {
        long now = clock.millis();
        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("firstName", user.getFirstName())
                .claim("lastName", user.getLastName())
                .claim("roles", user.getRoles().stream().map(Role::name).toList())
                .issuedAt(new Date(now))
                .expiration(new Date(now + accessTokenTtlMs))
                .signWith(signingKey, signingAlg)
                .compact();
    }

    /** A new random refresh token value (256 bits, hex). Store only its hash; see {@code AuthService}. */
    public String generateRefreshTokenValue() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /**
     * Verifies the signature and expiry and returns the claims.
     *
     * @throws io.jsonwebtoken.JwtException if the token is malformed, forged or expired
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .clock(() -> new Date(clock.millis()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * The Spring Security authorities for a parsed token's {@code roles} claim, one {@code ROLE_} per role.
     * A token without the claim gets none, so every rule that asks for an official role refuses it.
     */
    public static List<GrantedAuthority> authorities(Claims claims) {
        List<?> roles = claims.get("roles", List.class);
        if (roles == null) {
            return List.of();
        }
        return roles.stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }

    /** How long a refresh token lives, in milliseconds, from the setting {@code app.jwt.refresh-token-ttl-ms}. */
    public long getRefreshTokenTtlMs() {
        return refreshTokenTtlMs;
    }
}
