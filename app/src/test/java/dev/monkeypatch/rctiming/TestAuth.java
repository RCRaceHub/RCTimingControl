package dev.monkeypatch.rctiming;

import dev.monkeypatch.rctiming.api.auth.AuthResponse;
import dev.monkeypatch.rctiming.api.auth.LoginRequest;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Creates an official and signs them in over HTTP, so an integration test does not hand-build a {@link User} and a
 * login request of its own (about 45 tests used to).
 *
 * <p>Every call makes a new user with a random email, saves it and posts to {@code /api/v1/auth/login}, the same
 * path a browser takes, and fails the test if the sign-in is refused. It runs on the test thread; one instance is
 * shared by every test class through {@link Config}.
 */
public class TestAuth {

    /** The password of every user this creates. */
    public static final String PASSWORD = "password123";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TestHttp http;

    TestAuth(UserRepository users, PasswordEncoder passwordEncoder, TestHttp http) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.http = http;
    }

    /** Makes this available to every test class that extends {@link AbstractIntegrationTest}. */
    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        TestAuth testAuth(UserRepository users, PasswordEncoder passwordEncoder, TestHttp http) {
            return new TestAuth(users, passwordEncoder, http);
        }
    }

    /**
     * A user who is signed in.
     *
     * @param user  the saved user, with its id
     * @param token the bearer token the login returned
     */
    public record SignedIn(User user, String token) {

        /** The user's id. */
        public Long userId() {
            return user.getId();
        }
    }

    /** Makes a user with these roles and signs them in. */
    public SignedIn signIn(Set<Role> roles) {
        return signIn(roles, "Staff", "User");
    }

    /** Makes a user with these roles and name, for a test that reads the name back (an audit row's actor label). */
    public SignedIn signIn(Set<Role> roles, String firstName, String lastName) {
        User user = createUser(roles, firstName, lastName);
        return new SignedIn(user, login(user.getEmail(), PASSWORD));
    }

    /** Makes a user with these roles, signs them in and returns the bearer token. */
    public String tokenFor(Set<Role> roles) {
        return signIn(roles).token();
    }

    /** {@link #tokenFor(Set)} for a test that lists its roles inline. */
    public String tokenFor(Role... roles) {
        return tokenFor(Set.of(roles));
    }

    /** Saves a user with these roles and a random email, without signing them in. */
    public User createUser(Set<Role> roles) {
        return createUser(roles, "Staff", "User");
    }

    /** Saves a user with these roles and name and a random email, without signing them in. */
    public User createUser(Set<Role> roles, String firstName, String lastName) {
        User user = new User();
        user.setEmail("test-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setRoles(roles);
        Instant now = Instant.now(); // a test fixture's created time; no Clock is injected in tests
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        return users.save(user);
    }

    /** Signs in an existing user whose password is {@link #PASSWORD}; returns the bearer token. */
    public String login(String email, String password) {
        ResponseEntity<AuthResponse> response = http.postForEntity("/api/v1/auth/login",
                new LoginRequest(email, password), AuthResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().accessToken();
    }

    /** Headers that send this token as a bearer and JSON as the content type. */
    public static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
