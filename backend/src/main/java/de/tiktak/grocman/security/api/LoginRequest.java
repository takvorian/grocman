package de.tiktak.grocman.security.api;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/auth/login} (API-AUTH, W01.1).
 *
 * @param rememberMe "stay signed in": persistent cookie and 30 days idle timeout instead of 12 hours (Q-SEC-2, D6)
 */
public record LoginRequest(@NotNull String username, @NotNull String password, @Nullable Boolean rememberMe) {
}
