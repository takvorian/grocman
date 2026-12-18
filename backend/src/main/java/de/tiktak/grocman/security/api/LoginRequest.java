package de.tiktak.grocman.security.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/auth/login} (API-AUTH, W01.1).
 *
 * @param rememberMe "stay signed in": persistent cookie and 30 days idle timeout instead of 12 hours (Q-SEC-2, D6)
 */
public record LoginRequest(@NotNull @Size(max = LoginRequest.USERNAME_MAX_LENGTH) String username,
        @NotNull String password, @Nullable Boolean rememberMe) {

    /** Longer input cannot be a user name; the limit keeps the tracker of unknown names small (W01.2). */
    static final int USERNAME_MAX_LENGTH = 200;

    /** Never prints the password (logs, exception messages). */
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=***, rememberMe=" + rememberMe + "]";
    }
}
